package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.update.FakeGitHub
import de.pnientiedt.owncircle.update.Updater
import de.pnientiedt.owncircle.update.Updates
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real wiring of the screens, without a server. */
@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `a new install starts with the sign in`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Sign in with e-mail").assertExists()
            compose.onNodeWithText("Sign in with Google").assertExists()
        }
    }

    @Test
    fun `after the setup every tab opens`() {
        AppPrefs(app).onboarded = true

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("No report confirmed yet").assertExists()
            compose.onNodeWithText("Circle").performClick()
            compose.onNodeWithText("Create circle").assertExists()
            compose.onNodeWithText("Places").performClick()
            compose.onNodeWithText("New place here").assertExists()
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Delete my data").assertExists()
        }
    }

    private fun newerRelease() {
        AppGraph.get(app).updates =
            Updates(app, Updater(FakeGitHub().client), 100, true, System::currentTimeMillis, Dispatchers.Unconfined)
    }

    private val banner = "Update to 9.0.0 available"

    @Test
    fun `an update is shown during the setup`() {
        newerRelease()

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(banner).assertExists()
            compose.onNodeWithText("Sign in with e-mail").assertExists()
        }
    }

    @Test
    fun `an update is shown on every tab`() {
        AppPrefs(app).onboarded = true
        newerRelease()

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(banner).assertExists()
            listOf("Circle", "Places", "Settings").forEach { tab ->
                compose.onNodeWithText(tab).performClick()
                compose.onNodeWithText(banner).assertExists()
            }
        }
    }
}
