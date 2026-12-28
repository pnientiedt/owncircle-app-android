package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.await
import de.pnientiedt.owncircle.diagnosis.SendResult
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.text.DateFormat
import java.time.Duration
import java.util.Date

/** The switch for the recording, above the events. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class DiagnosisScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val graph = AppGraph.get(app)
    private var result = SendResult.SENT
    private var sends = 0

    @Before
    fun empty() = graph.diagnosis.clear()

    private fun show() = compose.setContent {
        OwnTheme {
            DiagnosticsScreen(send = { sends++; result }, back = {})
        }
    }

    private fun see(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))
        compose.onNodeWithText(text, substring = true).assertExists()
    }

    private fun tap(text: String) {
        see(text)
        compose.onNodeWithText(text, substring = true).performClick()
        compose.waitForIdle()
    }

    private val switch = isToggleable() and hasText("Record diagnostics")

    @Test
    fun `off at first, and switching it on says what that means`() {
        show()
        compose.onNode(switch).assertIsOff()

        compose.onNode(switch).performClick()

        compose.onNodeWithText("exact routes", substring = true).assertExists()
        compose.onNodeWithText("14 days", substring = true).assertExists()
        compose.onNodeWithText("3 days", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNode(switch).assertIsOff()
        assertFalse(graph.diagnosis.active)

        compose.onNode(switch).performClick()
        compose.onNodeWithText("Start recording").performClick()

        compose.onNode(switch).assertIsOn()
        assertTrue(graph.diagnosis.active)
        see("Recording until")
        compose.onNode(switch).performClick()
        compose.onNode(switch).assertIsOff()
        assertFalse(graph.diagnosis.active)
    }

    @Test
    fun `the end after three days can be seen`() {
        graph.diagnosis.start()
        ShadowSystemClock.advanceBy(Duration.ofDays(3))
        val ended = graph.diagnosis.endedByItself!!
        show()

        compose.onNode(switch).assertIsOff()
        see("Switched off by itself")
        see(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, java.util.Locale.ENGLISH).format(Date(ended)))
    }

    @Test
    fun `send now says how it went`() {
        graph.diagnosis.start()
        graph.diagnosis.serviceStarted()
        show()
        see("waiting")

        for ((given, text) in listOf(
            SendResult.SENT to "Sent.",
            SendResult.NOTHING to "Nothing to send.",
            SendResult.OFFLINE to "No connection",
            SendResult.LIMIT to "daily limit",
            SendResult.FAILED to "Could not send",
            SendResult.NOT_REGISTERED to "not registered",
        )) {
            result = given
            tap("Send now")
            see(text)
        }
        assertEquals(6, sends)
    }

    @Test
    fun `without anything recorded there is nothing to send`() {
        show()

        compose.onNodeWithText("Send now").assertDoesNotExist()
        compose.onNodeWithText("No events yet").assertExists()
    }

    @Test
    fun `switched off, the tapped button stays with its answer although nothing waits any more`() {
        graph.diagnosis.start()
        graph.diagnosis.serviceStarted()
        graph.diagnosis.stop()
        compose.setContent {
            OwnTheme { DiagnosticsScreen(send = { graph.diagnosis.clear(); SendResult.SENT }, back = {}) }
        }

        tap("Send now")

        see("Sent.")
        compose.onNodeWithText("Send now").assertExists()
    }

    @Test
    fun `while sending, the button keeps the focus and sends only once`() {
        graph.diagnosis.start()
        graph.diagnosis.serviceStarted()
        val answer = CompletableDeferred<SendResult>()
        compose.setContent {
            OwnTheme { DiagnosticsScreen(send = { sends++; answer.await() }, back = {}) }
        }

        tap("Send now")
        tap("Send now")

        // A disabled button would lose it.
        compose.onNodeWithText("Send now").assertIsEnabled()
        answer.complete(SendResult.SENT)
        see("Sent.")
        assertEquals(1, sends)
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-xhdpi")
    fun `in German with large text everything can be reached`() {
        RuntimeEnvironment.setFontScale(2f)
        graph.diagnosis.start()
        graph.diagnosis.serviceStarted()
        show()

        see("Diagnose aufzeichnen")
        see("Läuft bis")
        tap("Jetzt senden")
        see("Gesendet.")
        compose.onNodeWithText("Jetzt senden").assertHeightIsAtLeast(48.dp)
        compose.onNode(hasScrollAction()).performScrollToNode(isToggleable())
        compose.onNode(isToggleable()).performClick()
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText("genauen Wege", substring = true).assertExists()
        compose.onNodeWithText("Aufzeichnen").assertExists()
    }
}
