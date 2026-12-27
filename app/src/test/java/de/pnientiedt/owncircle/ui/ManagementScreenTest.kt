package de.pnientiedt.owncircle.ui

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.noHandOver
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.tracking.Places
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val FINE = "android.permission.ACCESS_FINE_LOCATION"
private const val COARSE = "android.permission.ACCESS_COARSE_LOCATION"

@RunWith(RobolectricTestRunner::class)
class ManagementScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val backend = FakeBackend()

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))

    private fun openIoBroker() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("ioBroker"))
        compose.onNode(hasText("ioBroker") and hasClickAction()).performClick()
        compose.waitForIdle()
    }

    private fun showCircle(): CircleViewModel {
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(ApplicationProvider.getApplicationContext()))
        compose.setContent { CircleScreen(model) }
        compose.waitForIdle()
        return model
    }

    @Test
    fun `only the creator sees the invitation`() {
        backend.circle(owner = "other")
        showCircle()

        assertEquals(0, compose.onAllNodesWithText("Invite").fetchSemanticsNodes().size)
    }

    @Test
    fun `a new adapter key can be copied together with the server address`() {
        backend.circle()
        val model = showCircle()
        openIoBroker()

        runBlocking { model.createAdapterKey("ioBroker") }
        compose.waitForIdle()
        compose.onNodeWithText("oca_secret").assertExists()
        compose.onNodeWithText("https://server.example").assertExists()
        compose.onNodeWithTag("copy-key").performScrollTo().performClick()

        val clipboard = app.getSystemService(ClipboardManager::class.java)
        assertEquals("oca_secret", clipboard.primaryClip?.getItemAt(0)?.text.toString())
    }

    @Test
    fun `a key is gone once the screen was left`() {
        backend.circle()
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(ApplicationProvider.getApplicationContext()))
        var visible by mutableStateOf(true)
        compose.setContent { if (visible) CircleScreen(model) }
        compose.waitForIdle()
        openIoBroker()
        runBlocking { model.createAdapterKey("ioBroker") }
        compose.waitForIdle()

        visible = false
        compose.waitForIdle()
        visible = true
        compose.waitForIdle()

        assertEquals(null, model.newKey)
        assertEquals(0, compose.onAllNodesWithText("oca_secret").fetchSemanticsNodes().size)
    }

    @Test
    fun `the settings show the events to the second`() {
        EventLog(app).add(1_000_000, "WifiLost")
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(1_000_000))
        compose.setContent { DiagnosticsScreen {} }

        scrollTo("$time  WifiLost")
    }

    @Test
    fun `only the events in sight are built`() {
        repeat(100) { EventLog(app).add(it * 1000L, "event $it") }
        compose.setContent { DiagnosticsScreen {} }

        compose.onNodeWithText("event 0", substring = true).assertDoesNotExist()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("event 0", substring = true))
        compose.onNodeWithText("event 0", substring = true).assertExists()
    }

    @Test
    fun `the settings show the installed version`() {
        compose.setContent { VersionScreen(null, null) {} }

        scrollTo("Version ${BuildConfig.VERSION_NAME}")
    }

    /** Answers every permission question with [result], as Android would. */
    private fun answering(result: Map<String, Boolean>) = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                val data = Intent()
                    .putExtra(RequestMultiplePermissions.EXTRA_PERMISSIONS, result.keys.toTypedArray())
                    .putExtra(
                        RequestMultiplePermissions.EXTRA_PERMISSION_GRANT_RESULTS,
                        result.values.map { if (it) 0 else -1 }.toIntArray(),
                    )
                dispatchResult(requestCode, Activity.RESULT_OK, data)
            }
        }
    }

    @Test
    fun `only the approximate location leads into the app settings`() {
        val answer = answering(mapOf(FINE to false, COARSE to true))
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides answer) {
                PermissionButton(listOf(FINE, COARSE))
            }
        }

        compose.onNodeWithText("Allow").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Allow").performClick()

        assertEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(app).nextStartedActivity?.action,
        )
    }

    @Test
    fun `deleting a place asks in a dialog`() {
        backend.circle(places = listOf(Places.home()))
        val model = PlacesViewModel(backend, { null }, { null }, {})
        model.edit("c1", listOf(Places.home()), Places.home())
        compose.setContent { PlaceScreen(model, style = null) }
        compose.waitForIdle()

        compose.onNodeWithText("Delete").performScrollTo().performClick()
        assertTrue(backend.calls.isEmpty())
        compose.onNodeWithTag("confirm").performClick()
        compose.waitForIdle()

        assertEquals(listOf("deletePlace home"), backend.calls)
    }

    @Test
    fun `the arrow back from the ioBroker page discards the new key`() {
        backend.circle()
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(ApplicationProvider.getApplicationContext()))
        compose.setContent { CircleScreen(model) }
        compose.waitForIdle()
        openIoBroker()
        runBlocking { model.createAdapterKey("ioBroker") }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()

        assertEquals(null, model.newKey)
    }
}
