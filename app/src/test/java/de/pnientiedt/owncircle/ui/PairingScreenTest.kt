package de.pnientiedt.owncircle.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.pairing.Handover
import de.pnientiedt.owncircle.service.EventLog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PairingScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val backend = FakeBackend()
    private var handover = Handover.PAIRED

    private fun showCircle(): CircleViewModel {
        val model = CircleViewModel(backend, "https://server.example", {}) { _, _, _ -> handover }
        compose.setContent { CircleScreen(model, scanner = { found, _ -> found(SCANNED) }) }
        compose.waitForIdle()
        return model
    }

    private fun scan() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Pair ioBroker"))
        compose.onNodeWithText("Pair ioBroker").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun `the app asks before a key is created, and says what ioBroker may read`() {
        backend.circle()
        showCircle()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Create adapter key"))

        scan()

        compose.onNodeWithText("ioBroker can then read all locations of the circle \"Family\".").assertExists()
        assertTrue(backend.calls.isEmpty())
        compose.onNodeWithTag("pair-confirm").performClick()
        compose.waitForIdle()

        assertEquals(listOf("createAdapterKey ioBroker"), backend.calls)
        compose.onNodeWithText("ioBroker is paired.").assertExists()
        compose.onNodeWithText("oca_secret").assertDoesNotExist()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("ioBroker is paired.").assertDoesNotExist()
    }

    @Test
    fun `with several circles one is chosen`() {
        backend.circle("c1", "me")
        backend.circle("c2", "me")
        backend.circles[1] = backend.circles[1].copy(name = "Friends")
        showCircle()
        scan()

        compose.onNodeWithTag("pair-circle-c2").performClick()
        compose.onNodeWithText("ioBroker can then read all locations of the circle \"Friends\".").assertExists()
        compose.onNodeWithTag("pair-confirm").performClick()
        compose.waitForIdle()

        assertEquals(1, backend.circles[1].adapterKeys.size)
    }

    @Test
    fun `an unreachable adapter is explained, and nothing is copied or logged`() {
        backend.circle()
        handover = Handover.UNREACHABLE
        showCircle()
        scan()

        compose.onNodeWithTag("pair-confirm").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("same Wi-Fi", substring = true).assertExists()
        compose.onNodeWithText("show the code again", substring = true).assertExists()
        assertNull(app.getSystemService(ClipboardManager::class.java).primaryClip)
        assertTrue(EventLog(app).entries().isEmpty())
    }

    @Test
    fun `no link from outside reaches the app`() {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse(SCANNED)).addCategory(Intent.CATEGORY_BROWSABLE)
        val own = app.packageManager.queryIntentActivities(link, 0).filter { it.activityInfo.packageName == app.packageName }

        assertTrue(own.isEmpty())
    }

    @Test
    fun `no camera and no unencrypted traffic for the app`() {
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)

        assertTrue("android.permission.CAMERA" !in info.requestedPermissions.orEmpty())
        assertEquals(0, info.applicationInfo!!.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
    }
}
