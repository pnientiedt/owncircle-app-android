package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.account.AppPrefs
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
}
