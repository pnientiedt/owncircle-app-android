package de.pnientiedt.owncircle.update

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/** The answers of GitHub and the download, against a stand-in for GitHub. */
class UpdaterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val github = FakeGitHub()
    private val updater = Updater(github.client)
    private val release = Release("9.0.0", APK_URL, 1000, null)

    private fun files() = folder.root.list().orEmpty().toList()

    @Test
    fun `the latest release of this repository is asked without anything that identifies anybody`() {
        assertEquals(Answer(release), updater.latest(installed = 100))

        val request = github.requests.single()
        assertEquals(
            "https://api.github.com/repos/pnientiedt/owncircle-app-android/releases/latest",
            request.url.toString(),
        )
        assertEquals("GET", request.method)
        assertEquals(setOf("Accept", "User-Agent"), request.headers.names())
        assertEquals("OwnCircle", request.header("User-Agent"))
    }

    @Test
    fun `redirects never leave HTTPS`() {
        assertFalse(Updater.client().followSslRedirects)
    }

    @Test
    fun `without an answer there is nothing to say`() {
        github.offline = true
        assertEquals(null, updater.latest(installed = 100))
    }

    @Test
    fun `a repository without a release has no update`() {
        github.status = 404
        assertEquals(Answer(null), updater.latest(installed = 100))
    }

    @Test
    fun `a refusal of GitHub tells nothing about updates`() {
        listOf(403, 429, 500).forEach {
            github.status = it
            assertEquals(Answer(null, known = false), updater.latest(installed = 100))
        }
    }

    @Test
    fun `the download reports its progress and leaves the whole file`() {
        github.apk = ByteArray(100_000) { it.toByte() }
        val seen = mutableListOf<Int>()

        val file = updater.download(release.copy(size = 100_000, sha256 = sha256(github.apk)), folder.root) { seen += it }

        assertArrayEquals(github.apk, file.readBytes())
        assertEquals(seen.sorted().distinct(), seen)
        assertEquals(100, seen.last())
        assertEquals(listOf(file.name), files())
    }

    @Test
    fun `a whole file is not loaded again`() {
        updater.download(release, folder.root) {}
        updater.download(release, folder.root) {}

        assertEquals(1, github.downloads)
    }

    @Test
    fun `older files are removed`() {
        folder.newFile("owncircle-1.0.0.apk")
        folder.newFile("owncircle-9.0.0.apk.part")

        val file = updater.download(release, folder.root) {}

        assertEquals(listOf(file.name), files())
    }

    private fun failsAndLeavesNothing(wanted: Release = release) {
        assertThrows(IOException::class.java) { updater.download(wanted, folder.root) {} }
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `a broken connection leaves nothing behind, and the next try works`() {
        github.breakAfter = 500
        failsAndLeavesNothing()

        github.breakAfter = null
        assertEquals(1000, updater.download(release, folder.root) {}.length())
    }

    @Test
    fun `a file of the wrong size is thrown away`() {
        github.apk = ByteArray(999)
        failsAndLeavesNothing()
        github.apk = ByteArray(1001)
        failsAndLeavesNothing()
    }

    @Test
    fun `a file with other content is thrown away`() {
        failsAndLeavesNothing(release.copy(sha256 = sha256(ByteArray(1000))))
    }

    @Test
    fun `an error answer is no APK`() {
        github.status = 500
        failsAndLeavesNothing()
    }

    @Test
    fun `nothing is loaded without HTTPS`() {
        failsAndLeavesNothing(release.copy(url = "http://github.com/owncircle.apk"))
        assertEquals(0, github.requests.size)
    }
}
