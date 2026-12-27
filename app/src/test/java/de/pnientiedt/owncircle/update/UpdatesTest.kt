package de.pnientiedt.owncircle.update

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.derivedStateOf
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.R
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import kotlin.coroutines.CoroutineContext

private const val MINUTE = 60_000L
private const val HOUR = 3_600_000L

@RunWith(RobolectricTestRunner::class)
class UpdatesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val github = FakeGitHub()
    private var now = 1_000 * HOUR
    private val dir = File(app.cacheDir, "updates")
    private val apk = File(dir, "owncircle-9.0.0.apk")

    private fun updates(
        enabled: Boolean = true,
        installed: Int = 100,
        io: CoroutineDispatcher = Dispatchers.Unconfined,
    ) = Updates(app, Updater(github.client), installed, enabled, { now }, io)

    /** Background work that waits while [hold] is set, until [release]. */
    private class Held : CoroutineDispatcher() {
        var hold = false
        private val blocks = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (hold) blocks.add(block) else block.run()
        }

        fun release() {
            hold = false
            while (blocks.isNotEmpty()) blocks.removeFirst().run()
        }
    }

    private fun startedAll() = generateSequence(::started).map { it.action }.toList()

    /** Loaded while the app was in the background, so that it waits for the return. */
    private fun waitingForReturn(io: Held) = updates(io = io).also {
        runBlocking {
            it.check()
            it.install()
        }
    }

    @Before
    fun device() {
        // FileProvider remembers its folders for the process; Robolectric gives every test new ones.
        FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
            .let { (it.get(null) as MutableMap<*, *>).clear() }
        installedSignedBy("ours")
        archive(apk)
        allowInstalls(true)
    }

    private fun allowInstalls(allowed: Boolean) = shadowOf(app.packageManager).setCanRequestPackageInstalls(allowed)

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    /** Open, in the foreground, with the update found. */
    private fun open() = updates().also {
        runBlocking {
            it.resumed()
            it.check()
        }
    }

    @Test
    fun `what shows that one is up to date hears of the answer`() = runBlocking {
        github.status = 404
        val updates = updates()
        val shown = derivedStateOf { updates.upToDate }
        assertFalse(shown.value)

        updates.check()

        assertTrue(shown.value)
    }

    @Test
    fun `up to date is what GitHub has said within the last day`() = runBlocking {
        github.status = 404
        val updates = updates()
        assertFalse(updates.upToDate)

        updates.check()
        assertTrue(updates.upToDate)

        now += 24 * HOUR
        assertFalse(updates.upToDate)
    }

    @Test
    fun `opening finds the update without loading it`() {
        val updates = open()

        assertEquals("9.0.0", updates.offer?.version)
        assertEquals(0, github.downloads)
        assertNull(updates.error)
    }

    @Test
    fun `an opening within a minute of the answer does not ask again`() {
        open()
        now += MINUTE - 1
        val again = open()

        assertEquals(1, github.requests.size)
        assertEquals("9.0.0", again.offer?.version)
    }

    @Test
    fun `an opening a minute after the answer shows a release published since`() {
        github.status = 404
        val updates = open()
        assertNull(updates.offer)

        now += MINUTE
        github.status = 200
        runBlocking { updates.check() }

        assertEquals("9.0.0", updates.offer?.version)
    }

    @Test
    fun `a refusal of GitHub is silent and the next opening asks again`() {
        github.status = 403
        val updates = open()
        assertNull(updates.offer)
        assertNull(updates.error)
        assertNull(updates.search)

        github.status = 200
        runBlocking { updates.check() }

        assertEquals("9.0.0", updates.offer?.version)
    }

    @Test
    fun `the time an older version remembered does not count`() {
        app.getSharedPreferences("update", 0).edit().putLong("checked", now).commit()

        assertEquals("9.0.0", open().offer?.version)
    }

    @Test
    fun `a clock set back does not stop the checks`() {
        open()
        now -= 24 * HOUR
        open()

        assertEquals(2, github.requests.size)
    }

    @Test
    fun `without a network nothing happens and the next opening asks again`() {
        github.offline = true
        val updates = open()
        assertNull(updates.offer)
        assertNull(updates.error)

        github.offline = false
        runBlocking { updates.check() }
        assertEquals("9.0.0", updates.offer?.version)
    }

    @Test
    fun `an error of GitHub keeps what was found before`() {
        open()
        now += MINUTE
        github.status = 500

        assertEquals("9.0.0", open().offer?.version)
    }

    @Test
    fun `a release that was taken back is no longer offered`() {
        open()
        now += MINUTE
        github.status = 404

        assertNull(open().offer)
    }

    @Test
    fun `after the update nothing is offered and the file is gone`() {
        val updates = open()
        runBlocking { updates.install() }

        val after = updates(installed = 90_000)
        runBlocking { after.check() }

        assertNull(after.offer)
        assertFalse(apk.exists())
    }

    @Test
    fun `a build that takes no updates asks nobody`() {
        val updates = updates(enabled = false)
        runBlocking { updates.check() }

        assertNull(updates.offer)
        assertEquals(0, github.requests.size)
    }

    @Test
    fun `the debug build takes no updates`() {
        val updates = AppGraph.get(app).updates
        runBlocking { updates.check() }

        assertFalse(updates.enabled)
    }

    @Test
    fun `installing hands the file to the system installer`() {
        val updates = open()

        runBlocking { updates.install() }

        val intent = started()!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals("content://${app.packageName}.updates/updates/owncircle-9.0.0.apk", intent.dataString)
        assertEquals(
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
            intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        assertFalse(updates.busy)
    }

    @Test
    fun `a failed download is told and can be tried again`() {
        val updates = open()
        github.breakAfter = 10

        runBlocking { updates.install() }
        assertEquals(R.string.error_update_download, updates.error)
        assertFalse(updates.busy)
        assertNull(started())

        github.breakAfter = null
        runBlocking { updates.install() }
        assertNull(updates.error)
        assertEquals(Intent.ACTION_VIEW, started()?.action)
    }

    private fun refused() {
        val updates = open()

        runBlocking { updates.install() }

        assertEquals(R.string.error_update_invalid, updates.error)
        assertNull(started())
        assertFalse(apk.exists())
    }

    @Test
    fun `another app is not installed`() {
        archive(apk, packageName = "org.example.other")
        refused()
    }

    @Test
    fun `an APK signed by somebody else is not installed`() {
        archive(apk, key = "theirs")
        refused()
    }

    @Test
    fun `an APK that is not newer is not installed`() {
        archive(apk, version = 100)
        refused()
    }

    @Test
    fun `a file Android cannot read is not installed`() {
        shadowOf(app.packageManager).setPackageArchiveInfo(apk.path, null)
        refused()
    }

    @Test
    fun `without the permission the setting opens and the return goes on without a second download`() {
        allowInstalls(false)
        val updates = open()

        runBlocking { updates.install() }
        val setting = started()!!
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, setting.action)
        assertEquals("package:${app.packageName}", setting.dataString)

        allowInstalls(true)
        updates.paused()
        runBlocking { updates.resumed() }

        assertEquals(Intent.ACTION_VIEW, started()?.action)
        assertEquals(1, github.downloads)
    }

    @Test
    fun `a return without the permission does not open the setting again`() {
        allowInstalls(false)
        val updates = open()
        runBlocking { updates.install() }
        started()

        updates.paused()
        runBlocking { updates.resumed() }
        assertNull(started())

        runBlocking { updates.install() }
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, started()?.action)
        assertEquals(1, github.downloads)
    }

    @Test
    fun `a download that ends in the background waits for the return`() {
        val updates = open()
        updates.paused()

        runBlocking { updates.install() }
        assertNull(started())

        runBlocking { updates.resumed() }
        assertEquals(Intent.ACTION_VIEW, started()?.action)
    }

    @Test
    fun `a tap while the return is still checking does not hand over twice`() {
        val io = Held()
        val updates = waitingForReturn(io)

        runBlocking {
            io.hold = true
            launch(start = CoroutineStart.UNDISPATCHED) { updates.resumed() }
            launch(start = CoroutineStart.UNDISPATCHED) { updates.install() }
            io.release()
        }

        assertEquals(listOf(Intent.ACTION_VIEW), startedAll())
        assertFalse(updates.busy)
    }

    @Test
    fun `leaving during the check keeps the install for the next return`() {
        val io = Held()
        val updates = waitingForReturn(io)

        runBlocking {
            io.hold = true
            launch(start = CoroutineStart.UNDISPATCHED) { updates.resumed() }
            updates.paused()
            io.release()
        }
        assertEquals(emptyList<String>(), startedAll())

        runBlocking { updates.resumed() }
        assertEquals(listOf(Intent.ACTION_VIEW), startedAll())
    }

    @Test
    fun `opening again during a slow answer does not ask twice`() {
        val io = Held()
        val updates = updates(io = io)

        runBlocking {
            io.hold = true
            launch(start = CoroutineStart.UNDISPATCHED) { updates.check() }
            launch(start = CoroutineStart.UNDISPATCHED) { updates.check() }
            io.release()
        }

        assertEquals(1, github.requests.size)
        assertEquals("9.0.0", updates.offer?.version)
    }

    @Test
    fun `searching asks at once and finds a release published since`() {
        github.status = 404
        val updates = open()

        github.status = 200
        runBlocking { updates.search() }

        assertEquals(2, github.requests.size)
        assertEquals(Search.FOUND, updates.search)
        assertEquals("9.0.0", updates.offer?.version)
    }

    @Test
    fun `searching says that this is the newest version`() {
        github.release = releaseJson(tag = "v0.0.1")
        val updates = updates()

        runBlocking { updates.search() }

        assertEquals(Search.CURRENT, updates.search)
        assertNull(updates.offer)
    }

    @Test
    fun `searching says that it did not work and keeps what was found`() {
        val updates = open()

        github.offline = true
        runBlocking { updates.search() }
        assertEquals(Search.FAILED, updates.search)

        github.offline = false
        github.status = 403
        runBlocking { updates.search() }
        assertEquals(Search.FAILED, updates.search)
        assertEquals("9.0.0", updates.offer?.version)
    }

    @Test
    fun `searching twice while the answer is out asks once`() {
        val io = Held()
        val updates = updates(io = io)

        runBlocking {
            io.hold = true
            launch(start = CoroutineStart.UNDISPATCHED) { updates.search() }
            launch(start = CoroutineStart.UNDISPATCHED) { updates.search() }
            assertEquals(Search.RUNNING, updates.search)
            io.release()
        }

        assertEquals(1, github.requests.size)
        assertEquals(Search.FOUND, updates.search)
    }

    @Test
    fun `searching during the question of the opening waits for its answer`() {
        val io = Held()
        val updates = updates(io = io)

        runBlocking {
            io.hold = true
            launch(start = CoroutineStart.UNDISPATCHED) { updates.check() }
            launch(start = CoroutineStart.UNDISPATCHED) { updates.search() }
            assertEquals(Search.RUNNING, updates.search)
            io.release()
        }

        assertEquals(1, github.requests.size)
        assertEquals(Search.FOUND, updates.search)
    }

    @Test
    fun `the next opening forgets what the search said`() {
        github.status = 404
        val updates = open()
        runBlocking { updates.search() }
        assertEquals(Search.CURRENT, updates.search)

        runBlocking { updates.check() }

        assertNull(updates.search)
    }

    @Test
    fun `a build that takes no updates does not search either`() {
        val updates = updates(enabled = false)

        runBlocking { updates.search() }

        assertNull(updates.search)
        assertEquals(0, github.requests.size)
    }
}
