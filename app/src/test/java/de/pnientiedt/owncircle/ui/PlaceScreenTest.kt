package de.pnientiedt.owncircle.ui

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.pnientiedt.owncircle.FakeBackend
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

    private fun show(place: Place? = home) {
        backend.circle(places = listOfNotNull(place))
        runBlocking {
            if (place == null) model.startNewPlace("c1", emptyList()) else model.edit("c1", listOf(place), place)
        }
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                OwnTheme {
                    PlaceScreen(model, style = "style", map = { _, _, _, metersPerDp, _ -> Text("map $metersPerDp") })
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
        compose.onNodeWithTag("placeRadius").assertExists()
        compose.onNodeWithContentDescription("Home").assertExists()
        compose.onNodeWithText("Delete").assertExists()
        compose.onNodeWithText("Save").assertExists()

        compose.runOnIdle { model.draft = model.draft!!.copy(radius = 300.0) }

        compose.onNodeWithText("map 2.0").assertExists()
        assertEquals(2, compose.onAllNodes(hasText("300 m")).fetchSemanticsNodes().size)
    }

    @Test
    fun `up to 150 m a metre is a dp on the map, beyond that the map zooms out`() {
        assertEquals(1.0, metersPerDp(50.0), 0.0)
        assertEquals(1.0, metersPerDp(150.0), 0.0)
        assertEquals(4.0, metersPerDp(600.0), 0.0)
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
    fun `the radius label leaves the attribution readable, also at large radius and large text`() {
        show()
        for (scale in listOf(1f, 2f)) {
            for (radius in listOf(100.0, 150.0, 2000.0)) {
                compose.runOnIdle {
                    fontScale = scale
                    model.draft = model.draft!!.copy(radius = radius)
                }
                val label = compose.onNodeWithTag("placeRadius").getUnclippedBoundsInRoot()
                val source = compose.onNodeWithTag("attribution").getUnclippedBoundsInRoot()
                val case = "$radius m at $scale: label $label, attribution $source"
                assertTrue(case, label.bottom <= source.top)
                // The sheet starts at 372.
                assertTrue(case, source.bottom <= 372.dp)
            }
        }
    }
}
