package de.pnientiedt.owncircle.ui

import android.app.Application
import android.content.ClipboardManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.tracking.Places
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ManagementScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val backend = FakeBackend()

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))

    private fun showCircle(): CircleViewModel {
        val model = CircleViewModel(backend, "https://server.example", {})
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
        val model = CircleViewModel(backend, "https://server.example", {})
        var visible by mutableStateOf(true)
        compose.setContent { if (visible) CircleScreen(model) }
        compose.waitForIdle()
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
    fun `deleting a place asks in a dialog`() {
        backend.circle(places = listOf(Places.home()))
        val model = PlacesViewModel(backend, { null }, { null }, {})
        compose.setContent { PlacesScreen(model) }
        compose.waitForIdle()

        scrollTo("Delete")
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        assertTrue(backend.calls.isEmpty())
        compose.onNodeWithTag("confirm").performClick()
        compose.waitForIdle()

        assertEquals(listOf("deletePlace home"), backend.calls)
    }
}
