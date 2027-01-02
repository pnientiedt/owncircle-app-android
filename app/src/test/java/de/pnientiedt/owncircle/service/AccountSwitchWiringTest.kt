package de.pnientiedt.owncircle.service

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.account.SignInResult
import de.pnientiedt.owncircle.api.MapStyles
import org.junit.Assert.assertThrows
import de.pnientiedt.owncircle.account.authStateOf
import de.pnientiedt.owncircle.account.idTokenOf
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.TrackingState
import de.pnientiedt.owncircle.tracking.Effect
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What happens to the phone when somebody else signs in. */
@RunWith(RobolectricTestRunner::class)
class AccountSwitchWiringTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val graph = AppGraph.get(app)

    @Before
    fun annaUsesThePhone() {
        runBlocking { graph.session.accept(authStateOf("anna")) }
        graph.deviceStore.saveKey("k1", "ocd_anna")
        graph.deviceStore.placesVersion = "v1"
        graph.deviceStore.lastConfirmed = 5
        graph.deviceStore.addBssid("c1", "home", Places.homeWifi)
        graph.queue.add(Effect.Report(Position(10.0, 20.0, 5f), emptySet(), true, 1))
        graph.prefs.consent = true
        graph.prefs.inCircle = true
        graph.prefs.onboarded = true
        EventLog(app).add(1, "WifiLost")
        StateStore(app).save(TrackingState(sharing = true, places = listOf(Places.home())))
        graph.diagnosis.start()
        graph.diagnosis.serviceStarted()
    }

    @Test
    fun `an expired sign in removes what the screens kept`() {
        graph.liveCache.saveStyles(MapStyles("https://tiles.example/light", "https://tiles.example/dark"))
        graph.session.signOut()

        assertThrows(SignInRequired::class.java) { runBlocking { graph.session.idToken() } }

        assertNull(graph.liveCache.styles())
    }

    private fun assertNothingOfAnnaIsLeft() {
        assertNull(graph.deviceStore.key)
        assertNull(graph.deviceStore.placesVersion)
        assertEquals(0L, graph.deviceStore.lastConfirmed)
        assertEquals(emptySet<Any>(), graph.deviceStore.pendingBssids())
        assertEquals(0, graph.queue.count())
        assertEquals(false, graph.prefs.consent)
        assertEquals(false, graph.prefs.inCircle)
        assertEquals(false, graph.prefs.onboarded)
        assertEquals(emptyList<LogEntry>(), EventLog(app).entries())
        assertEquals(TrackingState(), StateStore(app).load())
        assertEquals(false, graph.diagnosis.active)
        assertEquals(0L, graph.diagnosis.pendingBytes())
    }

    @Test
    fun `somebody else starts from the beginning`() = runBlocking {
        assertEquals(SignInResult.SWITCHED, graph.session.accept(authStateOf("ben")))

        assertNothingOfAnnaIsLeft()
        assertEquals(idTokenOf("ben"), graph.session.idToken())
    }

    @Test
    fun `the same person keeps everything`() = runBlocking {
        assertEquals(SignInResult.SIGNED_IN, graph.session.accept(authStateOf("anna")))

        assertEquals("ocd_anna", graph.deviceStore.key)
        assertEquals(1, graph.queue.count())
        assertEquals(true, graph.prefs.onboarded)
        assertEquals(true, StateStore(app).load().sharing)
    }

    @Test
    fun `a running flush is waited for, and nobody is signed in before the phone is empty`() = runBlocking {
        val flush = CompletableDeferred<Unit>()
        val running = launch { graph.sender.held { flush.await() } }
        yield()

        val switching = launch { graph.session.accept(authStateOf("ben")) }
        repeat(5) { yield() }
        // Nothing records any more, but key and session still belong together.
        assertEquals(false, StateStore(app).load().sharing)
        assertEquals("ocd_anna", graph.deviceStore.key)
        assertEquals(idTokenOf("anna"), graph.session.idToken())

        flush.complete(Unit)
        running.join()
        switching.join()

        assertNothingOfAnnaIsLeft()
        assertEquals(idTokenOf("ben"), graph.session.idToken())
    }

    @Test
    fun `the running service records nothing more for either of them`() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )
        StateStore(app).save(TrackingState())
        val controller = Robolectric.buildService(ServiceWithRecordedMotion::class.java).create()
        var startId = 0
        fun deliver() {
            controller.get().onStartCommand(shadowOf(app).nextStartedService, 0, ++startId)
            shadowOf(Looper.getMainLooper()).idle()
        }
        TrackingService.start(app)
        deliver()
        shadowOf(app).clearStartedServices()

        runBlocking { graph.session.accept(authStateOf("ben")) }
        deliver()

        assertEquals(true, controller.get().stopped)
        assertEquals(true, shadowOf(controller.get()).isStoppedBySelf)
        assertEquals(0, graph.queue.count())
    }
}
