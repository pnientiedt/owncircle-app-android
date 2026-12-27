package de.pnientiedt.owncircle.ui.map

import android.app.Application
import de.pnientiedt.owncircle.live.Snapshot
import de.pnientiedt.owncircle.live.LiveCache
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.account.SignInRequired
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        states += member("b", "Ben", lastSeen = now - 60_000 * 50, latitude = null, longitude = null)
    }
    private val connector = FakeConnector()
    private var styles: MapStyles? = MapStyles("https://tiles.example/light", "https://tiles.example/dark")
    private var shown: MapContent? = null
    private var mapFails = false
    private var problems = emptyList<StatusProblem>()
    private var openedMe = 0
    private val openedDays = mutableListOf<String>()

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

    private fun show(model: MapViewModel = model()) {
        compose.setContent {
            if (visible) OwnTheme {
                MapScreen(
                    model,
                    { problems },
                    openStatus = { openedMe++ },
                    openCircle = {},
                    openDay = { openedDays += it },
                    map = { content, _, failed, _ ->
                        shown = content
                        if (mapFails) failed() else Text("the map")
                    },
                )
            }
        }
        compose.waitForIdle()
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
    fun `a state older than 45 minutes is told as such, also to a screen reader`() {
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

        clock += 40 * 60_000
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
}
