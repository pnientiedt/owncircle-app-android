package de.pnientiedt.owncircle.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.tracking.WifiSuggestion
import de.pnientiedt.owncircle.api.SearchHit
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.tracking.Fix
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.WifiId
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp")
class PlaceScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val backend = FakeBackend()
    private var wifi: WifiId? = null
    private val model = PlacesViewModel(backend, { Fix(Places.LAT, Places.LON, 10f, null, 0) }, { wifi }, {})
    private val home = Places.home().copy(home = true, wifis = listOf(PlaceWifi("HomeNet", listOf("aa"))))

    private var fontScale by mutableFloatStateOf(1f)

    private var moved: (Double, Double, Double) -> Unit = { _, _, _ -> }

    private fun show(place: Place? = home) {
        backend.circle(places = listOfNotNull(place))
        runBlocking {
            if (place == null) model.startNewPlace("c1", emptyList()) else model.edit("c1", listOf(place), place)
        }
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                OwnTheme {
                    PlaceScreen(
                        model,
                        style = "style",
                        map = { _, _, _, metersPerDp, _, onMoved, _ ->
                            moved = onMoved
                            Text("map $metersPerDp")
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun stored() = backend.circles.single().places.single()

    @Test
    fun `an existing place has its title, its radius on the map and in the sheet, and both buttons`() {
        show()

        compose.onNodeWithText("Edit place").assertExists()
        compose.onNodeWithTag("pin").assertExists()
        compose.onNodeWithContentDescription("Home").assertExists()
        compose.onNodeWithText("Delete").assertExists()
        compose.onNodeWithText("Save").assertExists()

        compose.runOnIdle { model.radius(300.0) }

        compose.onNodeWithText("map 3.0").assertExists()
        compose.onNodeWithText("300 m").assertExists()
    }

    @Test
    fun `a circle grows on the map up to 100 dp, beyond that the map zooms out`() {
        assertEquals(1.25, metersPerDp(50.0), 0.0)
        assertEquals(1.25, metersPerDp(125.0), 0.0)
        assertEquals(6.0, metersPerDp(600.0), 0.0)
    }

    @Test
    fun `a new place has its own title and nothing to delete`() {
        show(null)

        compose.onNodeWithText("New place").assertExists()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Save").assertExists()
    }

    @Test
    fun `a stored network can be removed and taken back before saving`() {
        show()
        compose.onNodeWithText("Recognises arrival within seconds").assertExists()

        tap("Remove")
        tap("Add")
        tap("Save")

        assertEquals(listOf(PlaceWifi("HomeNet", listOf("aa"))), stored().wifis)
    }

    @Test
    fun `a removed network is gone once saved, also the one the phone is connected to`() {
        wifi = WifiId("HomeNet", "bb")
        show()

        tap("Remove")
        tap("Save")

        assertEquals(emptyList<PlaceWifi>(), stored().wifis)
    }

    @Test
    fun `the connected network is offered to be added`() {
        wifi = WifiId("Office", "cc")
        show(home.copy(wifis = emptyList()))

        tap("Add")
        tap("Save")

        assertEquals(listOf(PlaceWifi("Office", listOf("cc"))), stored().wifis)
    }

    @Test
    fun `the home switch marks the home`() {
        show(home.copy(home = false))
        val switch = isToggleable() and hasText("This is our home")
        compose.onNode(switch).assertIsOff().performScrollTo().performClick()
        compose.onNode(switch).assertIsOn()

        tap("Save")

        assertTrue(stored().home)
        assertNull(model.draft)
    }

    @Test
    fun `deleting asks, deletes and leaves the place`() {
        show()

        tap("Delete")
        assertTrue(backend.calls.isEmpty())
        compose.onNodeWithTag("confirm").performClick()
        compose.waitForIdle()

        assertEquals(listOf("deletePlace home"), backend.calls)
        assertNull(model.draft)
    }

    @Test
    fun `the arrow leads back without saving`() {
        show()

        compose.onNodeWithContentDescription("Back").performClick()

        assertNull(model.draft)
        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun `the attribution and the hint stay readable above the sheet, also with large text`() {
        show()
        for (scale in listOf(1f, 2f)) {
            compose.runOnIdle { fontScale = scale }
            val hint = compose.onNodeWithTag("moveHint").getUnclippedBoundsInRoot()
            val source = compose.onNodeWithTag("attribution").getUnclippedBoundsInRoot()
            val case = "at $scale: hint $hint, attribution $source"
            assertTrue(case, hint.bottom <= source.top)
            // The sheet starts at 372.
            assertTrue(case, source.bottom <= 372.dp)
        }
    }

    @Test
    fun `a new place offers the connected wifi as a switch and shows the field for the address`() {
        wifi = WifiId("Office", "cc")
        show(null)

        compose.onNodeWithContentDescription("Search address").assertExists()
        compose.onNodeWithText("Move the map until the pin fits").assertExists()
        compose.onNodeWithText("For example Grandparents").assertExists()
        val switch = isToggleable() and hasText("Remember Wi-Fi “Office”")
        compose.onNode(switch).assertIsOn()

        compose.runOnIdle { model.draft = model.draft!!.copy(name = "Work") }
        tap("Save")

        assertEquals(listOf(PlaceWifi("Office", listOf("cc"))), stored().wifis)
    }

    @Test
    fun `moving the map moves the place, and away from oneself the wifi is not offered any more`() {
        wifi = WifiId("Office", "cc")
        show(null)

        compose.runOnIdle { moved(Places.fix(500.0).lat, Places.LON, 1.5) }
        compose.waitForIdle()

        assertEquals(Places.fix(500.0).lat, model.draft!!.lat, 1e-9)
        compose.onNodeWithText("map 1.5").assertExists()
        compose.onNodeWithText("Remember Wi-Fi “Office”").assertDoesNotExist()
        compose.onNodeWithText("No Wi-Fi yet").assertExists()
        compose.onNodeWithText("We suggest one as soon as somebody there was connected").assertExists()
    }

    @Test
    fun `a place at somebody says whose position it is, how old and how accurate`() {
        runBlocking {
            model.startPlaceAt("c1", emptyList(), 11.0, 21.0, Origin("Anna", System.currentTimeMillis() - 4 * 60_000, 12f))
        }
        backend.circle()
        compose.setContent { OwnTheme { PlaceScreen(model, style = null) } }

        val whose = compose.onNodeWithText("At Anna, 4 min ago, accurate to 12 m").getUnclippedBoundsInRoot()
        // As drawn: close under the title.
        val title = compose.onNodeWithText("New place").getUnclippedBoundsInRoot()
        assertEquals(2f, (whose.top - title.bottom).value, 0.6f)
    }

    private fun searchFor(text: String) {
        compose.onNodeWithTag("search").performTextInput(text)
        compose.onNodeWithTag("search").performImeAction()
        compose.waitForIdle()
    }

    @Test
    fun `the address is searched when submitted, and a tapped hit moves the pin`() {
        show(null)
        backend.hits = listOf(
            SearchHit("Sample Street 12", "12345 Sampletown", 12.0, 22.0),
            SearchHit("Sample Street 12a", "12345 Sampletown", 12.1, 22.0),
        )

        compose.onNodeWithTag("search").performTextInput("Sample Street")
        assertEquals(emptyList<String>(), backend.searches)
        compose.onNodeWithTag("search").performImeAction()
        compose.waitForIdle()

        compose.onNodeWithText("2 results").assertExists()
        compose.onNodeWithText("Search: Nominatim, © OpenStreetMap", substring = true).assertExists()
        compose.onNodeWithText("Save").assertDoesNotExist()

        compose.onNodeWithText("Sample Street 12a").performClick()
        compose.waitForIdle()

        assertEquals(12.1, model.draft!!.lat, 1e-9)
        assertEquals("", model.draft!!.name)
        compose.onNodeWithText("Save").assertExists()
    }

    @Test
    fun `a search that cannot be done says so above the form, which stays usable`() {
        show(null)
        backend.searchFailure = IOException("offline")

        searchFor("Sample Street")

        compose.onNodeWithText("Search is unavailable").assertExists()
        compose.onNodeWithText("Save").assertExists()

        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Search is unavailable").assertDoesNotExist()
    }

    @Test
    fun `with large text the hint gives way to what the search says`() {
        fontScale = 2f
        show(null)
        compose.onNodeWithTag("moveHint").assertExists()

        searchFor("Nowhere")

        compose.onNodeWithTag("moveHint").assertDoesNotExist()
    }

    @Test
    fun `nothing found and a busy search each have their words`() {
        show(null)

        searchFor("Nowhere")
        compose.onNodeWithText("Nothing found").assertExists()

        backend.searchFailure = ApiException(429, "too_many_requests")
        searchFor(" 1")
        compose.onNodeWithText("Search is busy").assertExists()
    }

    @Test
    fun `suggestions of a place without wifi can be added or ignored, and that taken back, until saved`() {
        val work = home.copy(
            home = false, name = "Work", wifis = emptyList(),
            suggestions = listOf(
                WifiSuggestion("Guest-Net", listOf("cc"), 3, System.currentTimeMillis()),
                WifiSuggestion("Hotspot", listOf("dd"), 1, System.currentTimeMillis() - 24 * 60 * 60_000),
            ),
        )
        show(work)

        compose.onNodeWithText("No Wi-Fi yet, 2 found").assertExists()
        compose.onNodeWithText("On 3 days, last today").assertExists()
        compose.onNodeWithText("On 1 day, last yesterday").assertExists()

        compose.onNodeWithContentDescription("Add: Guest-Net").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Ignore: Hotspot").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Will be added when you save").assertExists()
        compose.onNodeWithText("Will be ignored when you save").assertExists()
        compose.onNodeWithContentDescription("Undo: Hotspot").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Will be ignored when you save").assertDoesNotExist()
        compose.onNodeWithContentDescription("Ignore: Hotspot").performScrollTo().performClick()
        tap("Save")

        assertEquals(listOf(PlaceWifi("Guest-Net", listOf("cc"))), backend.lastPlace!!.wifis)
        assertEquals(listOf("Hotspot"), backend.lastPlace!!.ignoreWifis)
    }
}
