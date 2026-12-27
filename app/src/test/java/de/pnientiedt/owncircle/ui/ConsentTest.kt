package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.AppPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ConsentTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val title = "Your circle can now see your day too"
    private val backend = FakeBackend().apply { consent = null }

    private fun launch(block: (ActivityScenario<MainActivity>) -> Unit) {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = backend
        ActivityScenario.launch(MainActivity::class.java).use(block)
    }

    @Test
    fun `somebody not asked yet sees the notice, and not now is stored as no`() = launch {
        compose.onNodeWithText(title).assertExists()
        compose.onNodeWithText("Not now").performScrollTo().performClick()

        compose.onNodeWithText(title).assertDoesNotExist()
        compose.onNodeWithText("Map").assertExists()
        assertEquals(listOf("consent false"), backend.calls)
    }

    @Test
    fun `agreeing is stored, and nobody is asked twice`() = launch { scenario ->
        compose.onNodeWithText("Agree").performScrollTo().performClick()
        compose.onNodeWithText(title).assertDoesNotExist()
        // The map asks for the settings of the server first, which come from another thread, which
        // waitForIdle does not see: only then does it look for the circles.
        val map = hasText("You are not in a circle yet.")
        compose.waitUntil(5_000) { compose.onAllNodes(map).fetchSemanticsNodes().isNotEmpty() }
        val asked = backend.meCalls

        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(5_000) { backend.meCalls > asked }
        compose.waitForIdle()

        compose.onNodeWithText(title).assertDoesNotExist()
        assertEquals(listOf("consent true"), backend.calls)
        // Only the map looks for the circles again.
        assertEquals(asked + 1, backend.meCalls)
    }

    @Test
    fun `if it cannot be saved, not now still goes on, and the next opening asks again`() {
        launch {
            backend.failure = IOException("offline")
            compose.onNodeWithText("Not now").performScrollTo().performClick()
            compose.onNodeWithText(title).assertDoesNotExist()
        }
        launch { compose.onNodeWithText(title).assertExists() }
    }

    @Test
    fun `agreeing without network stays on the notice and says why`() = launch {
        backend.failure = IOException("offline")
        compose.onNodeWithText("Agree").performScrollTo().performClick()

        compose.onNodeWithText(title).assertExists()
        compose.onNodeWithText("No connection to the server.").assertExists()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp")
    fun `the day ring is on top and the two answers stand at the bottom`() = launch {
        val ring = compose.onNodeWithTag("consentRing").getUnclippedBoundsInRoot()
        assertTrue("$ring", ring.top < 80.dp && ring.right - ring.left == 120.dp)
        val later = compose.onNodeWithText("Not now").getUnclippedBoundsInRoot()
        assertTrue("$later", later.bottom > 780.dp)
    }

    @Test
    fun `it can be changed under Me`() {
        backend.consent = false
        launch {
            compose.onNodeWithText(title).assertDoesNotExist()
            compose.onNodeWithText("Me").performClick()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Share history and alerts"))
            compose.onNode(isToggleable() and hasText("Share history and alerts")).performClick()
            compose.waitForIdle()

            assertEquals(listOf("consent true"), backend.calls)
        }
    }

    @Test
    fun `the switch is there, off, also when no answer could be stored`() = launch {
        backend.failure = IOException("offline")
        compose.onNodeWithText("Not now").performScrollTo().performClick()
        compose.onNodeWithText("Me").performClick()

        val switch = isToggleable() and hasText("Share history and alerts")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Share history and alerts"))
        compose.onNode(switch).assertIsOff()
        compose.onNode(switch).performClick()
        compose.waitForIdle()

        compose.onNode(switch).assertIsOn()
        assertEquals(listOf("consent true"), backend.calls)
    }
}
