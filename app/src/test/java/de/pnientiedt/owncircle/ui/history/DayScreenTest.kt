package de.pnientiedt.owncircle.ui.history

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.api.Day
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp")
class DayScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val clock = at("2026-12-27T20:00:00")
    private val date = LocalDate.parse("2026-12-26")
    private val backend = FakeBackend().apply {
        days["b/$date"] = Day(
            "b", "$date", at("2026-12-26T00:00:00"), at("2026-12-27T00:00:00"),
            listOf(
                Segment("stay", at("2026-12-26T00:00:00"), at("2026-12-26T08:00:00"), "home", "Home", lat = 1.0, lon = 2.0),
                Segment("trip", at("2026-12-26T08:00:00"), at("2026-12-26T08:25:00"), meters = 14_000),
                Segment("stay", at("2026-12-26T08:25:00"), at("2026-12-27T00:00:00"), address = "Street 12", lat = 1.1, lon = 2.1),
            ),
            listOf(listOf(at("2026-12-26T08:10:00").toDouble(), 1.05, 2.05)),
        )
    }
    private val model = DayViewModel(backend, { clock }, { zone })
    private var shown: DayMapContent? = null
    private var interactive: Boolean? = null

    private fun show(person: String = "b", back: Boolean = true, fontScale: Float = 1f) {
        val people = listOf(DayPerson("me", "Alex", 0, PersonState.PLACE), DayPerson("b", "Ben", 1, PersonState.MOVING))
        model.show("c1", person, people, mapOf("home" to 0), "me")
        if (back) model.date(date)
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            OwnTheme {
              CompositionLocalProvider(LocalDensity provides density) {
                DayScreen(
                    model,
                    MapStyles("https://tiles.example/light", "https://tiles.example/dark"),
                    back = model::close,
                    map = { content, free, _, _, _ ->
                        shown = content
                        interactive = free
                        Text("the map")
                    },
                )
              }
            }
        }
        compose.waitForIdle()
    }

    private fun entry(text: String) = compose.onNode(hasText(text))

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))

    @Test
    fun `with large text the arrows of the date keep their size, and a way is written below its name`() {
        show(fontScale = 2f)

        compose.onNodeWithContentDescription("Next day").assertWidthIsEqualTo(48.dp)
        scrollTo("14 km in 25 min")
        val title = compose.onNodeWithText("On the way", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val detail = compose.onNodeWithText("14 km in 25 min", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$detail below $title", detail.top >= title.bottom)
    }

    @Test
    fun `the day with its ring, the fixed map and the list`() {
        show()

        compose.onNodeWithText("Ben").assertExists()
        compose.onNodeWithContentDescription("The day as a 24 hour ring").assertExists()
        compose.onNodeWithText("the map").assertExists()
        assertEquals(false, interactive)
        scrollTo("2 places, 14 km on the way")
        scrollTo("until 8:00 AM")
        scrollTo("overnight")
        scrollTo("14 km in 25 min")
        scrollTo("Street 12")
        scrollTo("until midnight")
        assertEquals(1, shown!!.lines.size)
        assertEquals(2, shown!!.stays.size)
        assertEquals("https://tiles.example/light", shown!!.style)
    }

    @Test
    fun `an entry of the list is selected in the route too`() {
        show()
        scrollTo("Street 12")

        entry("Street 12").performClick()

        entry("Street 12").assertIsSelected()
        assertEquals(true, shown!!.stays.last().selected)
        assertEquals(true, shown!!.lines.single().faded)
    }

    @Test
    fun `a tap on the ring selects the segment there`() {
        show()

        // Three o'clock, right of the middle: 6 h, the night at home.
        compose.onNodeWithContentDescription("The day as a 24 hour ring")
            .performTouchInput { click(Offset(width * 0.925f, height * 0.5f)) }
        compose.waitForIdle()

        assertEquals(at("2026-12-26T00:00:00"), model.selected)
    }

    @Test
    fun `the full screen button takes the ring away, frees the map and keeps the selection`() {
        show()
        scrollTo("Street 12")
        entry("Street 12").performClick()

        scrollTo("Show large map")
        compose.onNodeWithText("Show large map").performClick()

        compose.onNodeWithContentDescription("The day as a 24 hour ring").assertDoesNotExist()
        assertEquals(true, interactive)
        compose.onNodeWithText("Street 12").assertExists()
        compose.onNodeWithText("from 8:25 AM").assertExists()
        assertEquals(listOf(1.1 to 2.1), shown!!.view.map { it.lat to it.lon })

        compose.onNodeWithContentDescription("Next section").performClick()
        compose.onNodeWithText("Whole day").assertExists()
        compose.onNodeWithContentDescription("Previous section").performClick()
        compose.onNodeWithContentDescription("Zoom in").assertExists()
        compose.onNodeWithContentDescription("Show the whole day").performClick()
        assertNull(model.selected)

        compose.onNodeWithContentDescription("Back to the day ring").performClick()
        compose.onNodeWithContentDescription("The day as a 24 hour ring").assertExists()
    }

    @Test
    fun `the day before the oldest cannot be chosen for others`() {
        show(back = false)
        model.date(LocalDate.parse("2026-11-28"))
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Previous day").assertIsNotEnabled()
    }

    @Test
    fun `today there is no day after`() {
        show(back = false)

        compose.onNodeWithContentDescription("Next day").assertIsNotEnabled()
    }

    @Test
    fun `without the consent of the person it says so`() {
        backend.dayFailure = ApiException(403, "forbidden")
        show()

        compose.onNode(hasText("Ben has not shared their history.", substring = true)).assertExists()
    }

    @Test
    fun `a day without data says so`() {
        backend.days.clear()
        show()

        compose.onNodeWithText("There is no data for this day.").assertExists()
        compose.onNodeWithText("Show large map").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de-rDE-w390dp-h844dp")
    fun `in german`() {
        show()

        scrollTo("2 Orte, 14 km unterwegs")
        scrollTo("bis 08:00")
        scrollTo("bis Mitternacht")
    }
}
