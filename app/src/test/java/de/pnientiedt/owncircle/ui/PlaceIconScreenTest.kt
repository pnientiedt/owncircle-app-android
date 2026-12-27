package de.pnientiedt.owncircle.ui

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.noHandOver
import de.pnientiedt.owncircle.tracking.Fix
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.ui.parts.title
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp")
class PlaceIconScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val backend = FakeBackend()
    private val work = Places.home(id = "work").copy(name = "Office", icon = "work")

    private fun show(vararg places: de.pnientiedt.owncircle.tracking.Place): PlacesViewModel {
        backend.circle(places = places.toList())
        val model = PlacesViewModel(backend, { Fix(Places.LAT, Places.LON, 10f, null, 0) }, { null }, {})
        runBlocking { model.load() }
        compose.setContent {
            val draft = model.draft
            if (draft != null) {
                PlaceScreen(model, style = null)
            } else {
                val circle = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(ApplicationProvider.getApplicationContext()))
                CircleScreen(circle, places = model)
            }
        }
        compose.waitForIdle()
        return model
    }

    private fun scrollTo(description: String) =
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription(description))

    private fun button(description: String) = compose.onNode(hasContentDescription(description) and hasClickAction())

    private fun radio(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun open(model: PlacesViewModel, current: String) {
        button("Symbol: $current").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun `the list shows the symbol of each place with words for screen readers`() {
        show(Places.home().copy(home = true), work)

        scrollTo("Home")
        compose.onNodeWithContentDescription("Home", useUnmergedTree = true).assertExists()
        scrollTo("Work")
        compose.onNodeWithContentDescription("Work", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the button opens the choice of 16, a tap takes one and closes, saving keeps it`() {
        val model = show(work)
        compose.runOnIdle { model.edit(model.places.single()) }
        open(model, "Work")

        compose.onNodeWithText("Choose symbol").assertExists()
        PlaceIcon.entries.forEach { radio(compose.activityString(it.title)).assertExists() }
        radio("Work").assertIsSelected()
        radio("Garden").assertIsNotSelected().performClick()
        compose.waitForIdle()

        assertEquals(0, compose.onAllNodesWithText("Choose symbol").fetchSemanticsNodes().size)
        button("Symbol: Garden").assertExists()
        assertTrue(backend.calls.isEmpty())
        runBlocking { model.save() }
        assertEquals("garden", backend.circles.single().places.single().icon)
    }

    @Test
    fun `a new place has the pin, the house as home, and a chosen one stays`() {
        val model = show()
        runBlocking { model.startNewPlace() }
        open(model, "Pin")
        radio("Pin").assertIsSelected()
        radio("Music").performClick()
        compose.waitForIdle()

        compose.runOnIdle { model.draft = model.draft!!.copy(home = true) }
        button("Symbol: Music").assertExists()

        compose.runOnIdle { model.draft = model.draft!!.copy(picked = null) }
        button("Symbol: Home").assertExists()
    }

    @Test
    fun `with large text two symbols share a row, so that no name is broken`() {
        RuntimeEnvironment.setFontScale(2f)
        val model = show(work)
        compose.runOnIdle { model.edit(model.places.single()) }
        open(model, "Work")

        fun top(name: String) = radio(name).fetchSemanticsNode().positionInRoot.y
        assertEquals(top("Pin"), top("Home"))
        assertTrue(top("Work") > top("Pin"))
    }

    @Test
    @Config(qualifiers = "de-w390dp-h844dp")
    fun `the symbols have German names`() {
        val model = show(work)
        compose.runOnIdle { model.edit(model.places.single()) }
        open(model, "Arbeit")

        compose.onNodeWithText("Symbol wählen").assertExists()
        listOf(
            "Stecknadel", "Zuhause", "Arbeit", "Schule", "Kita", "Familie", "Einkaufen", "Sport", "Arzt",
            "Restaurant", "Café", "Garten", "Bahnhof", "Auto", "Musik", "Herz",
        ).forEach { radio(it).assertExists() }
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.activityString(id: Int): String =
    androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().getString(id)
