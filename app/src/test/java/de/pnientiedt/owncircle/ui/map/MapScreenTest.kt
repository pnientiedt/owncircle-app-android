package de.pnientiedt.owncircle.ui.map

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import android.app.Application
import de.pnientiedt.owncircle.live.Snapshot
import de.pnientiedt.owncircle.live.LiveCache
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.account.SignInRequired
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.api.MemberDay
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.GeoPoint
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import de.pnientiedt.owncircle.tracking.Place
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.FakeConnector
import de.pnientiedt.owncircle.api.Config
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.domain.member
import de.pnientiedt.owncircle.live.BackendLiveSource
import de.pnientiedt.owncircle.live.LiveCircle
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as Robolectric
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Robolectric(qualifiers = "w390dp-h844dp")
class MapScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val now = 1_800_000_000_000L
    private var clock = now
    private val backend = FakeBackend().apply {
        circle()
        states += member("me", "Alex", lastSeen = now - 60_000 * 12, place = "Home", battery = 80, placeSince = now - 3_600_000)
        states += member("b", "Ben", lastSeen = now - 60_000 * 61, latitude = null, longitude = null)
    }
    private val connector = FakeConnector()
    private var styles: MapStyles? = MapStyles("https://tiles.example/light", "https://tiles.example/dark")
    private var shown: MapContent? = null
    private var mapFails = false
    private var problems = emptyList<StatusProblem>()
    private var openedMe = 0
    private val openedDays = mutableListOf<String>()
    private val createdAt = mutableListOf<String>()

    private fun model(cache: LiveCache = MemoryCache()) = MapViewModel(
        app,
        backend,
        { Config("r", "d", "c", mapStyles = styles) },
        LiveCircle(BackendLiveSource(backend), connector, CoroutineScope(Dispatchers.Unconfined), { clock }, cache),
        { clock },
    )

    private class MemoryCache : LiveCache {
        val kept = mutableMapOf<String, Snapshot>()
        override fun load(circleId: String) = kept[circleId]
        override fun save(circleId: String, snapshot: Snapshot) {
            kept[circleId] = snapshot
        }
        override fun remove(circleId: String) {
            kept -= circleId
        }
        override fun circles() = kept.keys.toSet()
    }

    /** The screen goes away and comes again. */
    private var visible by mutableStateOf(true)

    private fun visibleAgain() {
        visible = false
        compose.waitForIdle()
        visible = true
        compose.waitForIdle()
    }

    private fun show(model: MapViewModel = model(), fontScale: Float = 1f) {
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            if (visible) OwnTheme {
              CompositionLocalProvider(LocalDensity provides density) {
                MapScreen(
                    model,
                    { problems },
                    openStatus = { openedMe++ },
                    openCircle = {},
                    openDay = { openedDays += it },
                    createHere = { createdAt += it.personId },
                    map = { content, _, failed, modifier ->
                        shown = content
                        if (mapFails) failed() else Box(modifier.testTag("map")) { Text("the map") }
                    },
                )
              }
            }
        }
        compose.waitForIdle()
    }

    private fun tapMarker(id: String) {
        compose.runOnIdle { shown!!.pick(id) }
        compose.waitForIdle()
    }

    private fun onTheWay(id: String, name: String, accuracy: Float = 12f, minutes: Int = 4) =
        member(id, name, lastSeen = now - 60_000L * minutes, accuracy = accuracy)

    private fun anna(state: de.pnientiedt.owncircle.api.MemberState = onTheWay("a", "Anna"), history: Boolean = true) {
        backend.circles.replaceAll { it.copy(members = it.members + Member("a", "Anna", 1, history)) }
        backend.states += state
    }

    @Test
    fun `a tap on a person shows who, how far, how old and how accurate, instead of the list until closed`() {
        anna()
        show()

        tapMarker("a")

        compose.onNodeWithTag("personCard").assertExists()
        compose.onNodeWithText("On the way").assertExists()
        compose.onNodeWithText("4 min ago · accurate to 12 m").assertExists()
        compose.onNodeWithText("History").assertExists()
        compose.onNodeWithText("Create place here").assertExists()
        compose.onNodeWithTag("peopleSheet").assertDoesNotExist()
        assertEquals("a", shown!!.picked)

        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithTag("peopleSheet").assertExists()
        compose.onNodeWithTag("personCard").assertDoesNotExist()
        assertEquals(null, shown!!.picked)
    }

    @Test
    fun `the card leads to the history and to a new place at the person`() {
        anna()
        show()
        tapMarker("a")

        compose.onNodeWithText("History").performClick()
        compose.onNodeWithText("Create place here").performClick()

        assertEquals(listOf("a"), openedDays)
        assertEquals(listOf("a"), createdAt)
    }

    @Test
    fun `no new place at somebody who is at one, and no history that is not shared`() {
        anna(history = false, state = member("a", "Anna", lastSeen = now, place = "Home", accuracy = 12f))
        show()

        tapMarker("a")

        compose.onNodeWithText("Create place here").assertDoesNotExist()
        compose.onNodeWithText("History").assertDoesNotExist()
    }

    @Test
    fun `one's own history is always there`() {
        show()

        tapMarker("me")

        compose.onNodeWithText("History").assertExists()
    }

    @Test
    fun `an old and rough position says so and a place can still be made there`() {
        anna(onTheWay("a", "Anna", accuracy = 240f, minutes = 38))
        show()

        tapMarker("a")

        compose.onNodeWithText("This position is old and inaccurate. You can move the spot in the next step.").assertExists()
        compose.onNodeWithText("Create place here").performClick()
        assertEquals(listOf("a"), createdAt)
    }

    @Test
    fun `the card fits at large text with its buttons`() {
        anna(onTheWay("a", "Anna", accuracy = 240f, minutes = 38))
        show(fontScale = 2f)

        tapMarker("a")

        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        compose.onNodeWithText("Create place here").performScrollTo()
        assertTrue(compose.onNodeWithText("Create place here").getUnclippedBoundsInRoot().right <= screen.right)
    }

    @Test
    fun `the persons with their state, age and battery, and on the map only those with a position`() {
        show()

        compose.onNodeWithText("Alex").assertExists()
        compose.onNodeWithText("12 min ago · 80 %").assertExists()
        compose.onNodeWithText("Ben").assertExists()
        compose.onNodeWithText("No report since", substring = true).assertExists()
        compose.onNodeWithText("Live").assertExists()
        assertEquals(listOf("me"), shown!!.persons.map { it.id })
        assertEquals("https://tiles.example/light", shown!!.style)
    }

    @Test
    fun `a state older than 60 minutes is told as such, also to a screen reader`() {
        show()

        compose.onNodeWithContentDescription("Ben, No report since", substring = true).assertExists()
    }

    @Test
    fun `if the map does not load the list stays and says so`() {
        mapFails = true
        show()

        compose.onNodeWithText("The map cannot be loaded.").assertExists()
        compose.onNodeWithText("Alex").assertExists()
    }

    @Test
    fun `without the settings of the server there is no map, only the list`() {
        styles = null
        show()

        compose.onNodeWithText("The map cannot be loaded.").assertExists()
        compose.onNodeWithText("Alex").assertExists()
    }

    @Test
    fun `without connection it says from when the state is`() {
        backend.liveFailure = IOException("offline")
        connector.fails = true
        show()

        compose.onNodeWithText("No connection", substring = true).assertExists()
    }

    @Test
    fun `a problem with sharing is shown on the map and leads to the status`() {
        problems = listOf(StatusProblem.LOCATION_OFF)
        show()

        compose.onNodeWithText("Location is switched off").performClick()

        assertEquals(1, openedMe)
    }

    @Test
    fun `the camera leaves out what a notice covers too`() {
        show()
        val without = shown!!.covered.top

        problems = listOf(StatusProblem.LOCATION_OFF)
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()

        val notice = compose.onNodeWithText("Location is switched off").getUnclippedBoundsInRoot()
        assertTrue("$without less than ${shown!!.covered.top}", shown!!.covered.top > without)
        assertTrue("${shown!!.covered.top} dp covers $notice", shown!!.covered.top >= notice.bottom.value)
    }

    @Test
    fun `with a single circle its field opens nothing`() {
        backend.circles.subList(1, backend.circles.size).clear()
        show()

        compose.onNodeWithTag("circleField").assertIsNotEnabled()
    }

    @Test
    fun `with large text the button that shows all keeps its size`() {
        show(fontScale = 2f)

        compose.onNodeWithContentDescription("Show all").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `the day strip is loaded on opening and not again within five minutes`() {
        val model = model()
        show(model)

        assertEquals(1, backend.todayCalls)
    }

    @Test
    fun `an error lies on a surface of its own, readable over the map`() {
        backend.failure = IOException("offline")
        show()

        compose.onNodeWithTag("mapMessage").assertExists()
    }

    @Test
    fun `a state ages without any new message`() {
        show()
        compose.onNodeWithText("Alex").assertExists()
        assertEquals(PersonState.PLACE, shown!!.persons.single().state)

        clock += 50 * 60_000
        compose.mainClock.advanceTimeBy(61_000)
        compose.waitForIdle()

        assertEquals(PersonState.STALE, shown!!.persons.single().state)
    }

    @Test
    fun `the day strip is loaded again after five minutes`() {
        show()

        clock += 5 * 60_000
        compose.mainClock.advanceTimeBy(5 * 60_000 + 1_000)
        compose.waitForIdle()

        assertEquals(2, backend.todayCalls)
    }

    private fun pass(millis: Long) {
        clock += millis
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    @Test
    fun `a failing day strip is asked for again only after five minutes`() {
        backend.todayFailure = IOException("offline")
        show()

        repeat(20) { pass(1_000) }
        assertEquals(1, backend.todayCalls)
        pass(5 * 60_000L)

        assertEquals(2, backend.todayCalls)
    }

    @Test
    fun `a day strip failing after an earlier success does not loop either`() {
        show()
        backend.todayFailure = IOException("offline")

        pass(5 * 60_000L + 1_000)
        repeat(20) { pass(1_000) }

        assertEquals(2, backend.todayCalls)
    }

    @Test
    fun `after leaving the last circle nobody is listed, also after a restart`() {
        val cache = MemoryCache()
        val model = model(cache)
        show(model)
        compose.onNodeWithText("Alex").assertExists()
        backend.circles.clear()
        backend.states.clear()

        visibleAgain()

        compose.onNodeWithText("Alex").assertDoesNotExist()
        compose.onNodeWithText("You are not in a circle yet.").assertExists()
        assertEquals(emptyMap<String, Snapshot>(), cache.kept)
        assertEquals(emptyList<String>(), model.live.members.value.map { it.name })
    }

    @Test
    fun `the map comes back once the connection does`() {
        connector.fails = true
        mapFails = true
        val model = model()
        show(model)
        compose.onNodeWithText("The map cannot be loaded.").assertExists()
        mapFails = false
        connector.fails = false

        // The next attempt to connect works.
        model.live.stop()
        model.live.start("c1")
        compose.waitForIdle()

        compose.onNodeWithText("the map").assertExists()
    }

    @Test
    fun `opened without network and without a known circle it asks again`() {
        backend.failure = IOException("offline")
        show()
        compose.onNodeWithText("Alex").assertDoesNotExist()

        pass(31_000)

        compose.onNodeWithText("Alex").assertExists()
    }

    @Test
    fun `an expired sign in is told as such and offers to sign in`() {
        backend.liveFailure = SignInRequired()
        show()

        compose.onNodeWithText("Continue with email").assertExists()
    }

    @Test
    fun `somebody who joins meanwhile gets their colour`() {
        show()
        backend.circles.replaceAll { it.copy(members = it.members + Member("c", "Kim", 3)) }

        connector.send(
            """{"type":"member","member":{"personId":"c","name":"Kim","latitude":1.0,"longitude":2.0,""" +
                """"lastSeen":$now,"sharing":true}}""",
        )
        compose.waitForIdle()

        assertEquals(3, shown!!.persons.single { it.id == "c" }.color)
    }

    @Test
    fun `a circle left on this phone is gone at once, also without network`() {
        val cache = MemoryCache()
        val model = model(cache)
        show(model)

        model.left("c1")
        compose.waitForIdle()

        compose.onNodeWithText("Alex").assertDoesNotExist()
        assertEquals(emptyMap<String, Snapshot>(), cache.kept)
    }

    @Test
    fun `the cache of a circle viewed earlier is dropped once one was removed from it elsewhere`() {
        // After a restart only the chosen circle is known; the other one was looked at before.
        val cache = MemoryCache()
        cache.kept["old"] = Snapshot(listOf(member("z", "Zoe")), now)
        show(model(cache))

        assertEquals(setOf("c1"), cache.kept.keys)
    }

    @Test
    fun `tapping a person shows their day, and oneself is known`() {
        val model = model()
        show(model)

        compose.onNodeWithText("Ben").performClick()

        assertEquals(listOf("b"), openedDays)
        assertEquals("me", model.self)
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun textBounds(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test
    fun `the sheet is only as high as what it holds and the map fills the screen behind it`() {
        show()

        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val sheet = bounds("peopleSheet")
        assertEquals(screen.bottom, sheet.bottom)
        assertTrue("$sheet", sheet.bottom - sheet.top < 300.dp)
        assertEquals(screen.top, bounds("map").top)
        assertEquals(screen.bottom, bounds("map").bottom)
        // The map is told what lies over it, so that nobody is hidden there.
        assertTrue("${shown!!.covered}", shown!!.covered.bottom.dp >= sheet.bottom - sheet.top)
        assertTrue("${shown!!.covered}", shown!!.covered.top > 0)
    }

    @Test
    fun `with many persons the sheet takes half of the screen and scrolls`() {
        repeat(12) { backend.states += member("p$it", "Person $it", lastSeen = now) }
        show()

        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val sheet = bounds("peopleSheet")
        assertEquals((screen.bottom - screen.top) / 2, sheet.bottom - sheet.top)
    }

    @Test
    fun `with large text the sheet leaves more of the map, for the words on it`() {
        repeat(12) { backend.states += member("p$it", "Person $it", lastSeen = now) }
        show(fontScale = 2f)

        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val sheet = bounds("peopleSheet")
        assertEquals(((screen.bottom - screen.top) * 0.38f).value, (sheet.bottom - sheet.top).value, 1f)
    }

    @Test
    fun `the button that shows all floats just above the sheet`() {
        show()

        val button = compose.onNodeWithContentDescription("Show all").getUnclippedBoundsInRoot()
        val gap = bounds("peopleSheet").top - button.bottom
        assertTrue("$gap", gap > 0.dp && gap <= 32.dp)
    }

    @Test
    fun `a person row has name and report above the state and the day below, with a line between persons`() {
        backend.segments = listOf(MemberDay("me", listOf(Segment("stay", now - 3_600_000, now, "home"))))
        show()

        val name = textBounds("Alex")
        val report = textBounds("12 min ago · 80 %")
        val state = compose.onNode(hasText("Home since", substring = true), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val strip = compose.onAllNodesWithTag("dayStrip", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        assertTrue("$report beside $name", report.left > name.right && report.top < name.bottom)
        assertTrue("$state below $name", state.top >= name.bottom)
        assertTrue("$strip below $state", strip.top >= state.bottom)
        assertTrue("large: $state", state.bottom - state.top >= 24.dp)
        assertEquals(1, compose.onAllNodesWithTag("personLine", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `of a person not heard of the battery is the last known one`() {
        backend.states[1] = backend.states[1].copy(battery = 9)
        show()

        compose.onNodeWithText("Battery last 9 %").assertExists()
    }

    @Test
    fun `the head has the circle on the left and the connection in a field of its own`() {
        show()

        val circle = compose.onNodeWithTag("circleField").getUnclippedBoundsInRoot()
        val state = compose.onNodeWithTag("connectionField").getUnclippedBoundsInRoot()
        assertTrue("$circle left of $state", circle.right < state.left)
        compose.onNodeWithTag("liveDot", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `other connection states have no green dot`() {
        backend.liveFailure = IOException("offline")
        connector.fails = true
        show()

        compose.onNodeWithTag("connectionField").assertExists()
        compose.onNodeWithTag("liveDot", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the label under a marker says where the person is, and that place has no second label`() {
        backend.circle("c1", places = listOf(Place("home", "c1", "Home", 10.0, 20.0, 100.0, true)))
        backend.circles.removeAt(0)
        show()

        assertEquals("Home", shown!!.persons.single().caption)
        assertEquals(false, shown!!.places.single().labelled)
    }

    @Test
    fun `on the way a dotted line leads from the last stay over the live positions`() {
        backend.states[0] = member("me", "Alex", lastSeen = now - 60_000, latitude = 1.0, longitude = 2.0)
        backend.segments = listOf(
            MemberDay("me", listOf(Segment("stay", now - 7_200_000, now - 600_000, "home", lat = 0.5, lon = 1.5))),
        )
        show()
        assertEquals(listOf(GeoPoint(0.5, 1.5), GeoPoint(1.0, 2.0)), shown!!.ways.single().points)

        connector.send(
            """{"type":"member","member":{"personId":"me","name":"Alex","latitude":1.2,"longitude":2.2,""" +
                """"lastSeen":$now,"sharing":true}}""",
        )
        compose.waitForIdle()

        assertEquals(
            listOf(GeoPoint(0.5, 1.5), GeoPoint(1.0, 2.0), GeoPoint(1.2, 2.2)),
            shown!!.ways.single().points,
        )
        // From what was loaded anyway.
        assertEquals(1, backend.todayCalls)
        assertEquals(emptyList<String>(), backend.dayCalls)
    }

    @Test
    fun `at a place there is no dotted line`() {
        backend.segments = listOf(
            MemberDay("me", listOf(Segment("stay", now - 7_200_000, now, "home", lat = 0.5, lon = 1.5))),
        )
        show()

        assertEquals(emptyList<MapWay>(), shown!!.ways)
    }

    @Test
    fun `on the map the persons stand in the order of the circle, not of their reports`() {
        backend.circles[0] = backend.circles[0].copy(members = listOf(Member("z", "Zoe"), Member("me", "Alex")))
        backend.states.clear()
        backend.states += member("me", "Alex", lastSeen = now)
        backend.states += member("z", "Zoe", lastSeen = now - 60_000)
        show()

        assertEquals(listOf("z", "me"), shown!!.persons.map { it.id })
    }
}
