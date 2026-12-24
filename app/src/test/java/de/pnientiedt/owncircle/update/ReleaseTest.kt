package de.pnientiedt.owncircle.update

import de.pnientiedt.owncircle.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseTest {
    @Test
    fun `the version code is counted as the build counts it`() {
        assertEquals(BuildConfig.VERSION_CODE, versionCodeOf(BuildConfig.VERSION_NAME))
        assertEquals(10_203, versionCodeOf("1.2.3"))
        assertEquals(1, versionCodeOf("0.0.0"))
        listOf("1.2", "1.2.3.4", "1.2.x", "1.100.0", "1.-2.0", "", "1.2.3-rc1").forEach {
            assertNull(it, versionCodeOf(it))
        }
    }

    @Test
    fun `a newer published release with the APK is an update`() {
        assertEquals(
            Release("9.0.0", APK_URL, 1000, "ab12"),
            updateIn(releaseJson(digest = "ab12"), installed = 100),
        )
        assertEquals(Release("0.1.1", APK_URL, 1000, null), updateIn(releaseJson(tag = "v0.1.1"), installed = 100))
    }

    @Test
    fun `nothing else is an update`() {
        val none = mapOf(
            "same version" to releaseJson(tag = "v0.1.0"),
            "older version" to releaseJson(tag = "v0.0.9"),
            "draft" to releaseJson(draft = true),
            "pre-release" to releaseJson(prerelease = true),
            "no APK" to releaseJson(asset = "notes.txt"),
            "APK still uploading" to releaseJson(state = "starter"),
            "empty APK" to releaseJson(size = 0),
            "APK without HTTPS" to releaseJson(url = "http://github.com/owncircle.apk"),
            "unreadable tag" to releaseJson(tag = "nightly"),
            "tag without v" to releaseJson(tag = "9.0.0"),
            "not JSON" to "<html>",
            "other JSON" to """{"message":"Not Found"}""",
        )
        none.forEach { (case, answer) -> assertNull(case, updateIn(answer, installed = 100)) }
    }
}
