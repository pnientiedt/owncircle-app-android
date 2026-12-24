package de.pnientiedt.owncircle.service

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.Gps
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.TrackingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TrackingRuntimeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val orders = mutableListOf<Effect>()
    private val reports = mutableListOf<Effect.Report>()

    /** A new instance stands for a new process: only what was stored is left. */
    private fun process() = TrackingRuntime(
        StateStore(app),
        TrackingEngine(TrackingConfig()),
        { reports += it },
        { orders += it },
    )

    private fun atHome() = process().apply {
        dispatch(Event.PlacesChanged(listOf(Places.home()), 0))
        dispatch(Event.SharingOn(0))
        dispatch(Event.WifiConnected(Places.homeWifi, 1_000))
    }

    @Test
    fun `state survives the end of the process`() {
        atHome()
        val stored = StateStore(app).load()

        assertTrue(stored.sharing)
        assertEquals(setOf("home"), stored.placeIds)
        assertEquals(listOf(Places.home()), stored.places)

        orders.clear()
        process().dispatch(Event.WifiLost(60_000))

        assertTrue(Effect.SetGps(Gps.CHECK) in orders)
    }

    @Test
    fun `a new process restores its orders`() {
        atHome()
        orders.clear()

        process().resume()

        assertTrue(Effect.SetGps(Gps.OFF) in orders)
        assertEquals(1, orders.filterIsInstance<Effect.SetTimer>().size)
        assertEquals(1, orders.filterIsInstance<Effect.WatchArea>().size)
    }

    @Test
    fun `reports go to the sink, not to the sources`() {
        atHome()

        assertEquals(listOf(Position(Places.LAT, Places.LON, 100f)), reports.map { it.position })
        assertTrue(orders.none { it is Effect.Report })
    }

    @Test
    fun `the counting sink counts across processes`() {
        val report = Effect.Report(Position(Places.LAT, Places.LON, 1f), emptySet(), true, 0)
        CountingReportSink(app).add(report)
        CountingReportSink(app).add(report)

        assertEquals(2, CountingReportSink(app).count())
    }

    @Test
    fun `the event log keeps the last hundred entries, newest first`() {
        val log = EventLog(app)
        repeat(105) { log.add(it.toLong(), "event $it") }

        val entries = EventLog(app).entries()

        assertEquals(100, entries.size)
        assertEquals(LogEntry(104, "event 104"), entries.first())
        assertEquals(LogEntry(5, "event 5"), entries.last())
    }

    @Test
    fun `the connected wifi becomes a known place once`() {
        val position = Position(Places.LAT, Places.LON, 12f)
        val once = DebugPlaces.withWifiPlace(emptyList(), Places.homeWifi, position)
        val twice = DebugPlaces.withWifiPlace(once, Places.foreignBssid, position)

        val place = twice.single()
        assertEquals(100.0, place.radius, 0.0)
        assertEquals(listOf(Places.foreignBssid.bssid), place.wifis.single().bssids)
    }
}
