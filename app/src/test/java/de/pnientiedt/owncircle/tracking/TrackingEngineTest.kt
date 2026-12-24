package de.pnientiedt.owncircle.tracking

import de.pnientiedt.owncircle.tracking.Places.fix
import de.pnientiedt.owncircle.tracking.Places.foreignBssid
import de.pnientiedt.owncircle.tracking.Places.home
import de.pnientiedt.owncircle.tracking.Places.homeWifi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SEC = 1_000L
private const val MIN = 60 * SEC

class TrackingEngineTest {
    private val engine = TrackingEngine(TrackingConfig())

    /** Runs events through the engine and remembers the effects of the last one. */
    private inner class Run(places: List<Place> = listOf(home())) {
        var state = TrackingState()
        var effects = emptyList<Effect>()

        init {
            send(Event.PlacesChanged(places, 0))
            send(Event.SharingOn(0))
        }

        fun send(event: Event): Run {
            val (next, out) = engine.handle(state, event)
            state = next
            effects = out
            return this
        }

        val reports get() = effects.filterIsInstance<Effect.Report>()
        val gps get() = effects.filterIsInstance<Effect.SetGps>().map { it.mode }
        val timers get() = effects.filterIsInstance<Effect.SetTimer>().map { it.at }
        val areas get() = effects.filterIsInstance<Effect.WatchArea>()
        val learned get() = effects.filterIsInstance<Effect.LearnBssid>()
    }

    private fun atHomeOverWifi(places: List<Place> = listOf(home())) =
        Run(places).send(Event.WifiConnected(homeWifi, SEC))

    private fun inCheck() = atHomeOverWifi().send(Event.WifiLost(MIN))

    private fun resting() = Run(emptyList())
        .send(Event.NewFix(fix(500.0, at = 0)))
        .send(Event.NewFix(fix(510.0, at = 5 * MIN)))

    @Test
    fun `known wifi while away reports the place centre at once and stops gps`() {
        val run = atHomeOverWifi()

        val report = run.reports.single()
        assertEquals(setOf("home"), report.placeIds)
        assertEquals(Position(Places.LAT, Places.LON, 100f), report.position)
        assertTrue(report.sharing)
        assertEquals(listOf(Gps.OFF), run.gps)
    }

    @Test
    fun `motion and inaccurate fix outside are ignored while at a place over wifi`() {
        val run = atHomeOverWifi()

        run.send(Event.MotionStarted(vehicle = false, at = MIN))
        assertEquals(emptyList<Effect>(), run.effects)
        run.send(Event.NewFix(fix(400.0, accuracy = 500f, at = 2 * MIN)))
        assertEquals(emptyList<Effect>(), run.effects)
        assertEquals(setOf("home"), run.state.placeIds)
    }

    @Test
    fun `losing the known wifi starts a position check without leaving`() {
        val run = inCheck()

        assertEquals(listOf(Gps.CHECK), run.gps)
        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(listOf<Long?>(3 * MIN), run.timers)
        assertEquals(setOf("home"), run.state.placeIds)
    }

    @Test
    fun `fix surely outside during the check reports leaving and keeps moving`() {
        val run = inCheck().send(Event.NewFix(fix(300.0, at = MIN + 10 * SEC, speed = 1f)))

        assertEquals(emptySet<String>(), run.reports.single().placeIds)
        assertEquals(listOf(Gps.FOOT), run.gps)
        assertEquals(Gps.FOOT, run.state.gps)
    }

    @Test
    fun `two minutes without a fix outside keeps the place - router restart`() {
        val run = inCheck()
        run.send(Event.NewFix(fix(150.0, accuracy = 80f, at = 2 * MIN)))
        assertEquals(emptyList<Effect.Report>(), run.reports)

        run.send(Event.TimerFired(3 * MIN))

        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(setOf("home"), run.state.placeIds)
        assertEquals(listOf(Gps.OFF), run.gps)
        assertEquals(listOf(Effect.WatchArea(Places.LAT, Places.LON, 100.0)), run.areas)
    }

    @Test
    fun `known wifi returning during the check keeps the place silently`() {
        val run = inCheck().send(Event.WifiConnected(homeWifi, MIN + 30 * SEC))

        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(setOf("home"), run.state.placeIds)
        assertEquals(listOf(Gps.OFF), run.gps)
    }

    @Test
    fun `switching to another known bssid changes nothing`() {
        val places = listOf(home().copy(wifis = listOf(PlaceWifi("HomeNet", listOf(homeWifi.bssid, foreignBssid.bssid)))))
        val run = atHomeOverWifi(places)

        run.send(Event.WifiConnected(foreignBssid, MIN))

        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(emptyList<Gps>(), run.gps)
        assertEquals(setOf("home"), run.state.placeIds)
    }

    @Test
    fun `known ssid with foreign bssid far away is neither a place nor learned`() {
        val run = Run().send(Event.NewFix(fix(5_000.0, at = SEC)))

        run.send(Event.WifiConnected(foreignBssid, 2 * SEC))
        assertEquals(emptyList<Effect.LearnBssid>(), run.learned)
        run.send(Event.NewFix(fix(5_000.0, at = 3 * SEC)))

        assertEquals(emptyList<Effect.LearnBssid>(), run.learned)
        assertEquals(emptySet<String>(), run.state.placeIds)
        assertEquals(emptySet<String>(), run.reports.single().placeIds)
    }

    @Test
    fun `known ssid with foreign bssid and a fix in the place learns the bssid`() {
        val run = Run().send(Event.WifiConnected(foreignBssid, SEC))
        assertEquals(emptySet<String>(), run.state.placeIds)

        run.send(Event.NewFix(fix(20.0, at = 2 * SEC)))

        assertEquals(listOf(Effect.LearnBssid(home(), foreignBssid)), run.learned)
        assertEquals(setOf("home"), run.reports.single().placeIds)
        assertEquals(Position(Places.LAT, Places.LON, 100f), run.reports.single().position)
        assertEquals(listOf(Gps.OFF), run.gps)
        assertEquals(setOf("home"), run.state.wifiPlaceIds)
    }

    @Test
    fun `accurate fix in a place enters it`() {
        val run = Run().send(Event.NewFix(fix(20.0, accuracy = 20f, at = SEC)))

        assertEquals(setOf("home"), run.reports.single().placeIds)
    }

    @Test
    fun `inaccurate fix in a place does not enter it`() {
        val run = Run().send(Event.NewFix(fix(20.0, accuracy = 150f, at = SEC)))

        assertEquals(emptySet<String>(), run.reports.single().placeIds)
    }

    @Test
    fun `fast fix on foot switches to vehicle`() {
        val run = Run().send(Event.NewFix(fix(500.0, at = SEC, speed = 8f)))

        assertEquals(listOf(Gps.VEHICLE), run.gps)
    }

    @Test
    fun `five minutes within fifty metres rests`() {
        val run = resting()

        assertEquals(listOf(Gps.OFF), run.gps)
        assertEquals(1, run.areas.size)
        assertEquals(listOf<Long?>(35 * MIN), run.timers)
    }

    @Test
    fun `five minutes without any usable fix rests too`() {
        val run = Run(emptyList()).send(Event.TimerFired(5 * MIN))

        assertEquals(listOf(Gps.OFF), run.gps)
    }

    @Test
    fun `moving more than fifty metres restarts the standstill clock`() {
        val run = Run(emptyList())
            .send(Event.NewFix(fix(500.0, at = 0)))
            .send(Event.NewFix(fix(600.0, at = 4 * MIN)))
            .send(Event.NewFix(fix(600.0, at = 6 * MIN)))

        assertEquals(Gps.FOOT, run.state.gps)
    }

    @Test
    fun `motion while resting turns gps on`() {
        val run = resting().send(Event.MotionStarted(vehicle = true, at = 6 * MIN))

        assertEquals(listOf(Gps.VEHICLE), run.gps)
    }

    @Test
    fun `leaving the geofence while resting turns gps on`() {
        val run = resting().send(Event.LeftGeofence(6 * MIN))

        assertEquals(listOf(Gps.FOOT), run.gps)
    }

    @Test
    fun `timer after thirty minutes without gps sends the last state again`() {
        val run = atHomeOverWifi()

        run.send(Event.TimerFired(SEC + 30 * MIN))

        val report = run.reports.single()
        assertEquals(setOf("home"), report.placeIds)
        assertEquals(Position(Places.LAT, Places.LON, 100f), report.position)
        assertEquals(SEC + 30 * MIN, report.at)
        assertEquals(listOf<Long?>(SEC + 60 * MIN), run.timers)
    }

    @Test
    fun `two circles sharing one home are reported together`() {
        val run = atHomeOverWifi(listOf(home(), home(id = "other", circleId = "c2")))

        assertEquals(setOf("home", "other"), run.reports.single().placeIds)
    }

    @Test
    fun `removing the current place reports no place`() {
        val run = atHomeOverWifi().send(Event.PlacesChanged(emptyList(), MIN))

        assertEquals(emptySet<String>(), run.reports.single().placeIds)
    }

    @Test
    fun `a new place with the connected wifi is entered at once`() {
        val run = Run(emptyList()).send(Event.WifiConnected(homeWifi, SEC))

        run.send(Event.PlacesChanged(listOf(home()), MIN))

        assertEquals(setOf("home"), run.reports.single().placeIds)
    }

    @Test
    fun `sharing off sends a last report and stops everything`() {
        val run = atHomeOverWifi().send(Event.SharingOff(MIN))

        assertEquals(false, run.reports.single().sharing)
        assertEquals(listOf(Gps.OFF), run.gps)
        assertEquals(listOf<Long?>(null), run.timers)
        run.send(Event.WifiLost(2 * MIN))
        assertEquals(emptyList<Effect>(), run.effects)
    }

    @Test
    fun `resume restores gps, timer and watched area`() {
        val run = atHomeOverWifi()
        val restored = engine.resume(run.state)

        assertTrue(Effect.SetGps(Gps.OFF) in restored)
        assertNotNull(restored.filterIsInstance<Effect.SetTimer>().single().at)
        assertNotNull(restored.filterIsInstance<Effect.WatchArea>().singleOrNull())
    }

    @Test
    fun `switching to a foreign wifi without loss starts a check`() {
        val run = atHomeOverWifi().send(Event.WifiConnected(WifiId("Cafe", "cc:00:00:00:00:03"), MIN))

        assertEquals(listOf(Gps.CHECK), run.gps)
        assertEquals(emptyList<Effect.Report>(), run.reports)
    }

    @Test
    fun `no report without any known position`() {
        val run = Run().send(Event.SharingOff(SEC))

        assertNull(run.reports.singleOrNull())
    }

    @Test
    fun `switching sharing on again does not assume the wifi from before`() {
        val run = atHomeOverWifi().send(Event.SharingOff(MIN))

        run.send(Event.SharingOn(60 * MIN))

        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(listOf(Gps.FOOT), run.gps)
    }

    @Test
    fun `losing the wifi after an unconfirmed roam still starts a check`() {
        val run = atHomeOverWifi()
            .send(Event.WifiConnected(foreignBssid, MIN))
            .send(Event.TimerFired(3 * MIN))

        run.send(Event.WifiLost(10 * MIN))

        assertEquals(listOf(Gps.CHECK), run.gps)
    }

    @Test
    fun `places that no longer know the connected access point start a check`() {
        val relearn = home().copy(wifis = listOf(PlaceWifi("HomeNet", listOf(foreignBssid.bssid))))
        val run = atHomeOverWifi().send(Event.PlacesChanged(listOf(relearn), MIN))

        assertEquals(listOf(Gps.CHECK), run.gps)
        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(setOf("home"), run.state.placeIds)
    }

    @Test
    fun `a standstill deadline that only moves later leaves the alarm alone`() {
        val run = Run(emptyList()).send(Event.NewFix(fix(500.0, at = 0)))

        run.send(Event.NewFix(fix(900.0, at = 30 * SEC)))
        assertEquals(emptyList<Long?>(), run.timers)

        run.send(Event.TimerFired(5 * MIN))
        assertEquals(listOf<Long?>(5 * MIN + 30 * SEC), run.timers)
    }
}
