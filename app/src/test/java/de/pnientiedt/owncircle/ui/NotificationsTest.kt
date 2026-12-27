package de.pnientiedt.owncircle.ui

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.api.Muted
import de.pnientiedt.owncircle.api.NotificationSettings
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp")
class NotificationsTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val backend = FakeBackend().apply {
        circle("c1", places = listOf(Place("h", "c1", "Home", 1.0, 2.0, 100.0)))
        circles.replaceAll { it.copy(members = it.members + Member("a", "Anna", 1)) }
        notificationSettings = NotificationSettings(true, listOf(Muted("a", "h", "leave")))
    }
    private val model = NotificationsViewModel(backend)

    private fun show() {
        compose.setContent { OwnTheme { NotificationsScreen(model, back = {}) } }
        compose.waitForIdle()
    }

    private val master = "Report arrivals and departures"

    @Test
    fun `every other person with every place, arrival and departure apart`() {
        show()

        compose.onNode(isToggleable() and hasText(master)).assertIsOn()
        compose.onNodeWithText("When Anna").assertExists()
        compose.onNodeWithText("Home").assertExists()
        compose.onNodeWithText("arrives").assertIsSelected()
        compose.onNodeWithText("leaves").assertIsNotSelected()
        compose.onNodeWithText("When Alex").assertDoesNotExist()
    }

    @Test
    fun `a tap switches one of them off or on and saves`() {
        show()

        compose.onNodeWithText("arrives").performClick()
        compose.onNodeWithText("leaves").performClick()

        assertEquals(listOf(Muted("a", "h", "arrive")), backend.notificationSettings.muted)
        compose.onNodeWithText("arrives").assertIsNotSelected()
        compose.onNodeWithText("leaves").assertIsSelected()
    }

    @Test
    fun `the main switch switches everything off`() {
        show()

        compose.onNode(isToggleable() and hasText(master)).performClick()

        assertEquals(false, backend.notificationSettings.enabled)
        compose.onNodeWithText("arrives").assertIsNotSelected()
    }

    @Test
    fun `if saving fails the switch goes back and it says so`() {
        show()
        backend.failure = IOException("offline")

        compose.onNode(isToggleable() and hasText(master)).performClick()

        compose.onNode(isToggleable() and hasText(master)).assertIsOn()
        compose.onNodeWithText("No connection to the server.").assertExists()

        backend.failure = IOException("offline")
        compose.onNodeWithText("arrives").performClick()
        compose.onNodeWithText("arrives").assertIsSelected()
    }

    @Test
    fun `if loading fails it can be tried again, and nothing is saved meanwhile`() {
        backend.failure = IOException("offline")
        show()
        compose.onNodeWithText(master).assertDoesNotExist()

        compose.onNodeWithText("Try again").performClick()

        compose.onNode(isToggleable() and hasText(master)).assertIsOn()
        assertEquals(emptyList<String>(), backend.calls)
    }

    @Test
    fun `if android blocks notifications it says so and leads to the setting`() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        show()

        compose.onNodeWithText("Android does not allow notifications").performScrollTo().performClick()

        val intent: Intent = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, intent.action)
    }

    @Test
    fun `why nothing was saved and why Android is silent are notices`() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        show()
        backend.failure = IOException("offline")
        compose.onNode(isToggleable() and hasText(master)).performClick()

        listOf("No connection to the server.", "Android does not allow notifications").forEach {
            compose.onNode(hasText(it) and (hasTestTag("notice") or hasAnyAncestor(hasTestTag("notice")))).assertExists()
        }
    }

    @Test
    fun `home comes first among the places`() {
        backend.circles.replaceAll {
            it.copy(places = listOf(Place("w", "c1", "Arbeit", 1.0, 2.0, 100.0), Place("h", "c1", "Zuhause", 1.0, 2.0, 100.0, home = true)))
        }
        show()

        fun top(name: String) = compose.onNodeWithText(name).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("Zuhause") < top("Arbeit"))
    }
}
