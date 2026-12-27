package de.pnientiedt.owncircle.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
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
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.PendingPairing
import de.pnientiedt.owncircle.noHandOver
import de.pnientiedt.owncircle.pairing.Handover
import de.pnientiedt.owncircle.service.EventLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class PairingScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val backend = FakeBackend()
    private var handover = Handover.PAIRED
    private var revokeFails: () -> Unit = {}
    private val prefs = AppPrefs(app)

    private var download: suspend () -> Unit = {}
    private val scanner = object : CodeScanner {
        var there = true
        override suspend fun installed() = there
        override suspend fun install() {
            download()
            there = true
        }

        override fun scan(found: (String) -> Unit, failed: () -> Unit) = found(SCANNED)
    }

    private fun showCircle(): CircleViewModel {
        val model = CircleViewModel(
            backend, "https://server.example", {}, { _, _, _ -> revokeFails(); handover }, prefs,
        )
        compose.setContent { CircleScreen(model, scanner = scanner) }
        compose.waitForIdle()
        // Pairing is on the page of ioBroker.
        if (model.circle != null) {
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("ioBroker"))
            compose.onNode(hasText("ioBroker") and hasClickAction()).performClick()
            compose.waitForIdle()
        }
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
        compose.onNodeWithTag("pair-circle-c2").assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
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
    fun `the download of the scanner is shown, and can be tried again if it fails`() {
        backend.circle()
        val gate = CompletableDeferred<Unit>()
        scanner.there = false
        download = { gate.await() }
        showCircle()

        scan()
        compose.onNodeWithText("Downloading the code scanner", substring = true).assertExists()
        gate.completeExceptionally(IOException("blocked"))
        compose.waitForIdle()
        compose.onNodeWithText("could not be downloaded", substring = true).assertExists()
        download = {}
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("pair-confirm").assertExists()
    }

    @Test
    fun `if revoking fails too, both reasons are shown`() {
        backend.circle()
        handover = Handover.UNREACHABLE
        revokeFails = { backend.failure = IOException("offline") }
        showCircle()
        scan()

        compose.onNodeWithTag("pair-confirm").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("same Wi-Fi", substring = true).assertExists()
        compose.onNodeWithText("Revoke \"ioBroker\"", substring = true).assertExists()
    }

    @Test
    fun `a leftover of the last start is shown`() {
        backend.circle()
        prefs.savePairing(PendingPairing("c1", "a1", "ioBroker"))
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, prefs)

        compose.setContent { LeftoverPairing(model) }
        compose.waitForIdle()

        compose.onNodeWithText("A pairing was interrupted", substring = true).assertExists()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("A pairing was interrupted", substring = true).assertDoesNotExist()
    }

    /** The flag of the manifest is not all: a network security config would override it. */
    @Test
    fun `no network security config opens unencrypted traffic`() {
        fun elements(xml: XmlResourceParser) = generateSequence { xml.next() }
            .takeWhile { it != XmlPullParser.END_DOCUMENT }
            .filter { it == XmlPullParser.START_TAG }
            .map { xml.name to (0 until xml.attributeCount).associate { i -> xml.getAttributeName(i) to xml.getAttributeValue(i) } }
            .toList()

        val application = elements(app.assets.openXmlResourceParser("AndroidManifest.xml"))
            .single { it.first == "application" }.second
        val config = application["networkSecurityConfig"] ?: return

        val rules = elements(app.resources.getXml(config.removePrefix("@").toInt()))
        assertTrue(rules.none { it.second["cleartextTrafficPermitted"] == "true" })
    }

    @Test
    fun `no camera and no unencrypted traffic for the app`() {
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)

        assertTrue("android.permission.CAMERA" !in info.requestedPermissions.orEmpty())
        assertEquals(0, info.applicationInfo!!.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
    }

}
