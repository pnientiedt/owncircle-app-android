package de.pnientiedt.owncircle.ui.map

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.FakeConnector
import de.pnientiedt.owncircle.api.Config
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.api.MemberDay
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.member
import de.pnientiedt.owncircle.live.BackendLiveSource
import de.pnientiedt.owncircle.live.LiveCircle
import de.pnientiedt.owncircle.live.LiveMode
import de.pnientiedt.owncircle.live.PreferencesLiveCache
import de.pnientiedt.owncircle.live.StreamConnector
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as Robolectric

/** What is there before the server has answered; all persons and places are made up. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Robolectric(qualifiers = "w390dp-h844dp")
class MapStartTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var clock = 1_800_000_000_000L
    private val styles = MapStyles("https://tiles.example/light", "https://tiles.example/dark")
    private val cache = PreferencesLiveCache(app)
    private var configCalls = 0

    private fun backend() = FakeBackend().apply {
        circle(places = listOf(Place("home", "c1", "Home", 10.0, 20.0, 100.0, true)))
        circles.replaceAll { it.copy(members = listOf(Member("me", "Alex", 3))) }
        states += member("me", "Alex", lastSeen = clock - 60_000, place = "Home")
        segments = listOf(MemberDay("me", listOf(Segment("stay", clock - 3_600_000, clock, placeId = "home"))))
    }

    @Before
    fun forget() = cache.clear()

    /** Never gets a connection, like a network that does not answer. */
    private val hanging = StreamConnector { _, _, _ -> CompletableDeferred<AutoCloseable>().await() }

    private fun model(backend: FakeBackend, connector: StreamConnector = FakeConnector()) = MapViewModel(
        app,
        backend,
        { configCalls++; backend.gate?.await(); Config("r", "d", "c", mapStyles = styles) },
        LiveCircle(BackendLiveSource(backend), connector, CoroutineScope(Dispatchers.Unconfined), { clock }, cache.session()),
        { clock },
    )

    private fun TestScope.watch(model: MapViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.watch() }.also { runCurrent() }

    /** A visit that leaves its state behind. */
    private fun TestScope.visit(backend: FakeBackend = backend()): MapViewModel {
        val model = model(backend)
        watch(model).cancel()
        runCurrent()
        return model
    }

    private fun silent() = backend().apply { gate = CompletableDeferred() }

    private fun assertNothingKept(id: String = "c1") {
        assertNull(cache.circle(id))
        assertNull(cache.load(id))
        assertNull(cache.today(id, date()))
    }

    private fun date() = java.time.Instant.ofEpochMilli(clock).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()

    @Test
    fun `persons, colours, places, today and the style are there without the network`() = runTest {
        visit()

        val model = model(silent())

        assertEquals("c1", model.circle?.id)
        assertEquals(listOf("c1"), model.circles?.map { it.id })
        assertEquals(styles, model.styles)
        assertEquals(3, model.ownColor)
        assertEquals(listOf("me"), model.live.members.value.map { it.personId })
        assertEquals(1, model.today["me"]?.size)
        // Nothing of it is said to be current.
        assertEquals(LiveMode.CONNECTING, model.live.mode.value)
    }

    @Test
    fun `the first picture of the map screen shows it`() = runTest {
        visit()
        var first: MapContent? = null
        val model = model(silent(), hanging)

        compose.setContent {
            OwnTheme {
                MapScreen(
                    model, { emptyList() }, openStatus = {}, openCircle = {},
                    map = { content, _, _, modifier ->
                        if (first == null) first = content
                        Box(modifier.testTag("map"))
                    },
                )
            }
        }
        compose.waitForIdle()

        assertEquals(listOf("me"), first!!.persons.map { it.id })
        assertEquals(listOf("Home"), first!!.places.map { it.name })
        assertEquals(false, first!!.fresh)
        compose.onNodeWithText("Alex").assertExists()
        compose.onNodeWithText("Live").assertDoesNotExist()
    }

    @Test
    fun `a start with a kept state asks for nothing more`() = runTest {
        val without = backend()
        visit(without)
        val configs = configCalls
        val with = backend()

        visit(with)

        assertEquals(without.calls, with.calls)
        assertEquals(without.meCalls, with.meCalls)
        assertEquals(without.stateCalls, with.stateCalls)
        assertEquals(without.todayCalls, with.todayCalls)
        assertEquals(configs * 2, configCalls)
    }

    @Test
    fun `of today no coordinates, names or addresses are kept`() = runTest {
        val backend = backend()
        backend.segments = listOf(
            MemberDay("me", listOf(Segment("stay", clock - 3_600_000, clock, "home", "Home", address = "Test Way 9", lat = 51.5, lon = 7.5))),
        )
        visit(backend)

        assertEquals(
            listOf(Segment("stay", clock - 3_600_000, clock, "home")),
            cache.today("c1", date())?.get("me"),
        )
    }

    @Test
    fun `the segments of yesterday are never those of today`() = runTest {
        val model = visit()
        clock += 24 * 3_600_000

        assertEquals(emptyMap<String, Any>(), model.today)
        assertEquals(emptyMap<String, Any>(), model(silent()).today)
    }

    @Test
    fun `after leaving the screen nothing is told as current any more, not even asking`() = runTest {
        val model = model(backend(), StreamConnector { _, _, _ -> throw java.io.IOException() })
        val job = watch(model)
        assertEquals(LiveMode.POLLING, model.live.mode.value)

        job.cancel()
        runCurrent()

        assertEquals(LiveMode.CONNECTING, model.live.mode.value)
    }

    @Test
    fun `without the network the kept state stays`() = runTest {
        visit()
        val offline = backend().apply {
            failure = java.io.IOException()
            liveFailure = java.io.IOException()
            todayFailure = java.io.IOException()
        }
        val model = model(offline)

        watch(model)

        assertNotNull(model.circle)
        assertEquals(1, model.today["me"]?.size)
        assertEquals(listOf("me"), model.live.members.value.map { it.personId })
    }

    @Test
    fun `a circle one has left or was removed from is forgotten, and a late answer does not bring it back`() = runTest {
        val backend = backend()
        val model = visit(backend)
        val late = backend.circles.single()

        model.left("c1")
        model.live.cache.saveCircle(late)
        model.live.cache.saveToday("c1", date(), emptyMap())

        assertNothingKept()
    }

    @Test
    fun `after the phone was emptied nothing is written back by what was there before`() = runTest {
        val backend = backend()
        val model = visit(backend)

        cache.clear()
        model.live.cache.saveStyles(styles)
        model.live.cache.saveCircle(backend.circles.single())

        assertNothingKept()
        assertNull(cache.styles())
        assertNull(model(silent()).circle)
    }

    @Test
    fun `an expired sign in removes what was kept until one is signed in again`() = runTest {
        val backend = backend()
        val model = visit(backend)

        cache.distrust()
        model.live.cache.saveCircle(backend.circles.single())

        assertNothingKept()
        assertNull(cache.styles())
        assertNull(cache.circleRefs())

        cache.trust()
        model.live.cache.saveCircle(backend.circles.single())
        assertNotNull(cache.circle("c1"))
    }

    @Test
    fun `unusable kept data lead to loading as usual`() = runTest {
        visit()
        val preferences = app.getSharedPreferences("live", Application.MODE_PRIVATE)
        val edit = preferences.edit()
        preferences.all.keys.filter { it.startsWith("view") || it.startsWith("state-") }.forEach { edit.putString(it, "{\"x\":") }
        edit.commit()
        val model = model(backend())

        assertNull(model.circle)
        watch(model)

        assertEquals("c1", model.circle?.id)
        assertEquals(styles, model.styles)
    }

    @Test
    fun `the map stays covered until it has a view, also when there is nothing to show`() {
        val empty = MapContent("style", emptyList(), emptyList(), fresh = true)

        assertEquals(true, mapHidden(framed = false))
        assertEquals(false, mapHidden(framed = true))
        assertEquals(emptyList<Pair<Double, Double>>(), frameSpots(empty))
    }

    @Test
    fun `without persons the places give the view, once no persons are to be waited for`() {
        val place = MapContent("style", emptyList(), listOf(MapPlace("Home", 0, 10.0, 20.0, 100.0)))

        assertEquals(emptyList<Pair<Double, Double>>(), frameSpots(place))
        assertEquals(listOf(10.0 to 20.0), frameSpots(place.copy(fresh = true)))
        assertEquals(listOf(10.0 to 20.0), frameSpots(place.copy(offline = true)))
    }

    @Test
    fun `the map screen says so when there is no connection`() = runTest {
        visit()
        var last: MapContent? = null
        val offline = backend().apply {
            failure = java.io.IOException()
            liveFailure = java.io.IOException()
            todayFailure = java.io.IOException()
        }
        val model = model(offline)

        compose.setContent {
            OwnTheme {
                MapScreen(
                    model, { emptyList() }, openStatus = {}, openCircle = {},
                    map = { content, _, _, modifier -> last = content; Box(modifier.testTag("map")) },
                )
            }
        }
        compose.waitForIdle()

        assertEquals(LiveMode.OFFLINE, model.live.mode.value)
        assertEquals(true, last!!.offline)
    }

    @Test
    fun `the style is kept again after an expired sign in has been renewed`() = runTest {
        val model = visit()
        cache.distrust()
        cache.trust()

        watch(model)

        assertEquals(styles, cache.styles())
    }
}
