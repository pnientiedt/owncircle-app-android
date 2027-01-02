package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.api.KeyInfo
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.noHandOver
import de.pnientiedt.owncircle.tracking.Fix
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.WifiSuggestion
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.ui.parts.OwnDialog
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp")
class CircleScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val backend = FakeBackend()
    private var fix: Fix? = Fix(Places.LAT, Places.LON, 10f, null, 0)
    private val places = PlacesViewModel(backend, { fix }, { null }, {})
    private var notificationsOpened = 0

    private val home = Places.home().copy(
        home = true, wifis = listOf(PlaceWifi("HomeNet", emptyList())),
    )
    private val work = Places.home(id = "work").copy(name = "Work", radius = 150.0, wifis = emptyList(), icon = "work")

    private fun family(owner: String = "me") {
        backend.circle(owner = owner, places = listOf(work, home))
        backend.circles.replaceAll { it.copy(members = listOf(Member("a", "Anna", 1), Member("me", "Alex", 0))) }
        backend.states += MemberState(
            "a", "Anna", 1.0, 2.0, place = "Home", lastSeen = System.currentTimeMillis(),
        )
        backend.states += MemberState("me", "Alex", 1.0, 2.0, lastSeen = System.currentTimeMillis())
    }

    private fun show(): CircleViewModel {
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(app))
        compose.setContent {
            OwnTheme { CircleScreen(model, places = places, openNotifications = { notificationsOpened++ }) }
        }
        compose.waitForIdle()
        return model
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))

    private fun tap(text: String) {
        scrollTo(text)
        compose.onNode(hasText(text, substring = true) and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    private fun top(text: String) =
        compose.onNode(hasText(text, substring = true)).fetchSemanticsNode().positionInRoot.y

    @Test
    fun `persons have a ring in their real state, with the place or that it is oneself below the name`() {
        family()
        show()

        compose.onNodeWithText("Family").assertExists()
        compose.onNodeWithText("People").assertExists()
        compose.onNodeWithText("Anna", useUnmergedTree = true).assertExists()
        // Below Anna and as the name of the place itself
        assertEquals(2, compose.onAllNodesWithText("Home", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("You, creator", useUnmergedTree = true).assertExists()
        compose.onNode(hasContentDescription("Anna, Home", substring = true), useUnmergedTree = true).assertExists()
        compose.onNode(hasContentDescription("Alex, On the way", substring = true), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun `who is not the creator reads only You, and cannot invite`() {
        family(owner = "a")
        show()

        compose.onNodeWithText("You", useUnmergedTree = true).assertExists()
        assertEquals(0, count("You, creator"))
        assertEquals(0, count("Invite"))
    }

    @Test
    fun `the places stand on the page, home first, with radius and networks`() {
        family()
        show()

        scrollTo("150 m, no Wi-Fi")
        compose.onNodeWithText("100 m, 1 Wi-Fi", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Work", useUnmergedTree = true).assertExists()
        assertTrue(top("100 m, 1 Wi-Fi") < top("150 m, no Wi-Fi"))
    }

    @Test
    fun `a place without wifi says when some have been found`() {
        family()
        backend.circles.replaceAll { circle ->
            circle.copy(places = circle.places.map {
                if (it.id == "work") it.copy(suggestions = listOf(WifiSuggestion("Guest-Net", listOf("cc"), 3, 5))) else it
            })
        }
        show()

        scrollTo("No Wi-Fi yet, 1 found")
        compose.onNodeWithText("150 m", useUnmergedTree = true).assertExists()
        // As drawn: the hint is no heavier than the name of the place.
        val layout = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("No Wi-Fi yet, 1 found", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertEquals(FontWeight.SemiBold, layout.single().layoutInput.style.fontWeight)
    }

    @Test
    fun `a tap on a place opens it, and a new place starts where one stands`() {
        family()
        show()

        tap("150 m, no Wi-Fi")
        assertEquals("work", places.draft?.id)

        places.draft = null
        tap("New place")
        assertNotNull(places.draft)
        assertEquals("", places.draft?.name)
    }

    @Test
    fun `without a good position a new place starts with the people and places of the circle`() {
        family()
        fix = null
        show()

        tap("New place")

        // Between the places at 10 and the people at 1.
        assertEquals(5.5, places.draft!!.lat, 1e-9)
    }

    @Test
    fun `notifications and ioBroker share a card`() {
        family()
        show()

        scrollTo("Not paired")
        compose.onNodeWithText("At every arrival and departure", useUnmergedTree = true).assertExists()
        tap("Notifications")

        assertEquals(1, notificationsOpened)
    }

    @Test
    fun `ioBroker with a key is paired, and its page lists the keys`() {
        family()
        backend.circles.replaceAll { it.copy(adapterKeys = listOf(KeyInfo("a1", "Cellar", 0))) }
        show()

        scrollTo("Paired")
        tap("ioBroker")

        compose.onNodeWithText("Pair ioBroker").assertExists()
        compose.onNodeWithText("Cellar", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Revoke").performScrollTo().performClick()
        compose.onNodeWithText("Confirm").performClick()
        compose.waitForIdle()
        assertEquals(listOf("revokeAdapterKey a1"), backend.calls)

        compose.onNodeWithContentDescription("Back").performClick()
        scrollTo("Not paired")
    }

    @Test
    fun `inviting is a page of its own with the open invitations`() {
        family()
        backend.circles.replaceAll { it.copy(invitations = listOf("kim@example.org")) }
        show()
        assertEquals(0, count("kim@example.org"))

        tap("Invite")
        compose.onNodeWithText("No e-mail is sent.", substring = true).assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("Sam@example.org")
        compose.onNode(hasText("Invite") and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals(listOf("invite sam@example.org"), backend.calls)

        compose.onNodeWithText("kim@example.org", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("Withdraw")[0].performClick()
        compose.waitForIdle()
        assertEquals("revokeInvitation kim@example.org", backend.calls.last())
    }

    @Test
    fun `an open invitation is on the page without looking for it`() {
        family()
        backend.invitations += Invitation("c9", "Friends", "Kim")
        show()

        compose.onNodeWithText("Kim invites you to \"Friends\".").assertExists()
        compose.onNodeWithText("Accept").performClick()
        compose.waitForIdle()

        assertEquals(listOf("accept c9"), backend.calls)
    }

    @Test
    fun `the arrow opens the circles, the invitations and a new circle`() {
        family()
        backend.circle("c2", "me")
        backend.circles[1] = backend.circles[1].copy(name = "Friends")
        val model = show()
        assertEquals(0, count("Create circle"))

        compose.onNodeWithContentDescription("Switch circle").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Family") and hasClickAction()).assertIsSelected()
        compose.onNode(hasText("Friends") and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals("Friends", model.circle?.name)
        assertEquals(0, count("Create circle"))

        compose.onNodeWithContentDescription("Switch circle").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Club")
        compose.onNodeWithText("Create circle").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf("createCircle Club"), backend.calls)
    }

    @Test
    fun `without a circle the page offers to create one`() {
        show()

        compose.onNode(hasSetTextAction()).performTextReplacement("Club")
        compose.onNodeWithText("Create circle").performClick()
        compose.waitForIdle()

        assertEquals(listOf("createCircle Club"), backend.calls)
    }

    @Test
    fun `leaving is at the bottom and asks first`() {
        family()
        show()

        tap("Leave circle")
        assertTrue(backend.calls.isEmpty())
        compose.onNodeWithTag("confirm").performClick()
        compose.waitForIdle()

        assertEquals(listOf("leave c1"), backend.calls)
    }

    @Test
    fun `the circle sheet has the handle of the design`() {
        family()
        show()

        compose.onNodeWithContentDescription("Switch circle").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("sheetHandle", useUnmergedTree = true)
            .assertWidthIsEqualTo(40.dp).assertHeightIsEqualTo(4.dp)
    }

    @Test
    fun `the arrow stays when the first circle does not load`() {
        family()
        backend.circle("c2", "me")
        backend.circleFailure = IOException("offline")
        show()

        compose.onNodeWithContentDescription("Switch circle").assertExists()
    }

    @Test
    fun `an invitation card keeps away from the head`() {
        family()
        backend.invitations += Invitation("c9", "Friends", "Kim")
        show()

        val arrow = compose.onNodeWithContentDescription("Switch circle").getUnclippedBoundsInRoot()
        val text = compose.onNodeWithText("Kim invites you to \"Friends\".").getUnclippedBoundsInRoot()
        // 8 to the card and 14 inside it
        assertTrue("${text.top - arrow.bottom}", text.top - arrow.bottom >= 22.dp)
    }

    @Test
    fun `a dialog with more text than fits scrolls`() {
        compose.setContent {
            OwnTheme {
                OwnDialog(dismiss = {}, confirm = {}) { Text("long\n".repeat(200)) }
            }
        }

        compose.onNode(hasScrollAction()).assertExists()
    }

    @Test
    fun `long words in the titles are hyphenated, not cut`() {
        family()
        show()
        scrollTo("Notifications")

        val layout = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Notifications", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }

        assertEquals(Hyphens.Auto, layout.single().layoutInput.style.hyphens)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `with large text the answers to an invitation do not break within a word`() {
        family()
        backend.invitations += Invitation("c9", "Friends", "Kim")
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(app))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                OwnTheme { Box(Modifier.width(300.dp)) { CircleScreen(model, places = places) } }
            }
        }
        compose.waitForIdle()

        fun lines(word: String): Int {
            val layout = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(word, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            return layout.single().lineCount
        }
        assertEquals(1, lines("Accept"))
        assertEquals(1, lines("Decline"))
    }
}
