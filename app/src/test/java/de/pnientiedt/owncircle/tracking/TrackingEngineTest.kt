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

    private fun Run.since() = state.placesSince to state.placesCause

    @Test
    fun `arriving by wifi and by gps is a move at the time of the event`() {
        val wifi = Run().send(Event.NewFix(fix(5_000.0, at = SEC))).send(Event.WifiConnected(homeWifi, 7 * MIN))
        assertEquals(7 * MIN to PlacesCause.MOVED, wifi.since())
        assertEquals(7 * MIN, wifi.reports.single().placesSince)
        assertEquals(PlacesCause.MOVED, wifi.reports.single().placesCause)

        val gps = Run().send(Event.NewFix(fix(5_000.0, at = SEC))).send(Event.NewFix(fix(10.0, at = 6 * MIN)))
        assertEquals(6 * MIN to PlacesCause.MOVED, gps.since())
    }

    @Test
    fun `heartbeats and further movement keep since and cause`() {
        val run = atHomeOverWifi()
        val before = run.since()

        run.send(Event.TimerFired(run.state.heartbeatAt!!))
        assertEquals(before.first, run.reports.single().placesSince)
        assertEquals(before.second, run.reports.single().placesCause)

        val moving = Run().send(Event.NewFix(fix(5_000.0, at = SEC)))
        val away = moving.since()
        moving.send(Event.NewFix(fix(6_000.0, at = MIN)))
        assertEquals(away, moving.since())
    }

    @Test
    fun `adding moving or deleting a place is an edit`() {
        fun away() = Run(emptyList()).send(Event.NewFix(fix(0.0, at = SEC)))

        val added = away().send(Event.PlacesChanged(listOf(home()), 2 * MIN))
        assertEquals(2 * MIN to PlacesCause.EDITED, added.since())
        assertEquals(PlacesCause.EDITED, added.reports.single().placesCause)

        val moved = atHomeOverWifi().send(
            Event.PlacesChanged(listOf(home().copy(lat = Places.LAT + 1, wifis = emptyList())), 3 * MIN),
        )
        assertEquals(3 * MIN to PlacesCause.EDITED, moved.since())

        val deleted = atHomeOverWifi().send(Event.PlacesChanged(emptyList(), 4 * MIN))
        assertEquals(4 * MIN to PlacesCause.EDITED, deleted.since())
        assertEquals(PlacesCause.EDITED, deleted.reports.single().placesCause)
    }

    @Test
    fun `an edit that leaves the places as they are keeps since and cause`() {
        val run = atHomeOverWifi()
        val before = run.since()

        run.send(Event.PlacesChanged(listOf(home().copy(name = "Nest")), 5 * MIN))

        assertEquals(before, run.since())
    }

    @Test
    fun `switching sharing on is a start, also for the first place found then, the next change is a move`() {
        val run = Run()
        assertEquals(0L to PlacesCause.STARTED, run.since())

        run.send(Event.NewFix(fix(10.0, at = 2 * MIN)))
        assertEquals(2 * MIN to PlacesCause.STARTED, run.since())
        assertEquals(PlacesCause.STARTED, run.reports.single().placesCause)

        run.send(Event.NewFix(fix(900.0, at = 9 * MIN)))
        assertEquals(9 * MIN to PlacesCause.MOVED, run.since())

        assertEquals(SEC to PlacesCause.STARTED, atHomeOverWifi().since())
    }

    @Test
    fun `whoever was nowhere when sharing started arrives by moving`() {
        val run = Run().send(Event.NewFix(fix(5_000.0, at = SEC)))
        assertEquals(0L to PlacesCause.STARTED, run.since())

        run.send(Event.NewFix(fix(10.0, at = 30 * MIN)))

        assertEquals(30 * MIN to PlacesCause.MOVED, run.since())
    }

    @Test
    fun `a router restart changes neither since nor cause`() {
        val run = atHomeOverWifi()
        val before = run.since()

        run.send(Event.WifiLost(MIN)).send(Event.TimerFired(3 * MIN)).send(Event.WifiConnected(homeWifi, 4 * MIN))

        assertEquals(before, run.since())
    }

    @Test
    fun `leaving after losing the wifi carries the time the wifi went away`() {
        val run = inCheck().send(Event.NewFix(fix(300.0, at = MIN + 40 * SEC, speed = 1f)))

        assertEquals(MIN to PlacesCause.MOVED, run.since())
        assertEquals(MIN, run.reports.single().placesSince)
        assertEquals(MIN + 40 * SEC, run.reports.single().at)
    }

    @Test
    fun `leaving long after the check gave up carries its own time`() {
        val run = inCheck().send(Event.TimerFired(3 * MIN))
        run.send(Event.LeftGeofence(20 * MIN)).send(Event.NewFix(fix(300.0, at = 20 * MIN + 5 * SEC)))

        assertEquals(20 * MIN + 5 * SEC to PlacesCause.MOVED, run.since())
    }

    private fun onTheWay() = Run().send(Event.NewFix(fix(5_000.0, at = SEC)))

    @Test
    fun `a coarse fix on the way is neither sent nor taken as the own position`() {
        val run = onTheWay()
        val good = run.state.position

        run.send(Event.NewFix(fix(5_900.0, accuracy = 100f, at = MIN)))

        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(good, run.state.position)

        run.send(Event.NewFix(fix(6_000.0, accuracy = 99f, at = 2 * MIN)))
        assertEquals(99f, run.reports.single().position.accuracy)
    }

    @Test
    fun `a coarse fix in a place does not enter it, also with exactly 100 metres`() {
        val run = onTheWay().send(Event.NewFix(fix(20.0, accuracy = 100f, at = MIN)))

        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(emptySet<String>(), run.state.placeIds)
    }

    @Test
    fun `a coarse fix does not learn an access point`() {
        val run = onTheWay().send(Event.WifiConnected(foreignBssid, MIN))

        run.send(Event.NewFix(fix(20.0, accuracy = 100f, at = 2 * MIN)))

        assertEquals(emptyList<Effect.LearnBssid>(), run.learned)
        assertEquals(emptySet<String>(), run.state.placeIds)
    }

    @Test
    fun `a coarse fix does not hide the fresh good one from a new wifi`() {
        val run = Run().send(Event.NewFix(fix(20.0, at = SEC)))
            .send(Event.NewFix(fix(3_000.0, accuracy = 500f, at = 2 * SEC)))

        run.send(Event.WifiConnected(foreignBssid, 3 * SEC))

        assertEquals(1, run.learned.size)
    }

    @Test
    fun `a coarse fix that may still be in the place does not leave it`() {
        val run = inCheck().send(Event.NewFix(fix(300.0, accuracy = 250f, at = MIN + 10 * SEC)))

        assertEquals(emptyList<Effect.Report>(), run.reports)
        assertEquals(setOf("home"), run.state.placeIds)
        assertEquals(Gps.CHECK, run.state.gps)
    }

    @Test
    fun `a coarse fix surely outside leaves, reported with the last good position`() {
        val run = inCheck().send(Event.NewFix(fix(900.0, accuracy = 300f, at = MIN + 10 * SEC)))

        val report = run.reports.single()
        assertEquals(emptySet<String>(), report.placeIds)
        assertEquals(Position(Places.LAT, Places.LON, 100f), report.position)
        assertEquals(MIN to PlacesCause.MOVED, run.since())
        assertEquals(Gps.FOOT, run.state.gps)
    }

    @Test
    fun `with only coarse fixes the alarm reports the last good position`() {
        val run = onTheWay()
        val good = run.state.position
        for (minute in 1..4) run.send(Event.NewFix(fix(5_000.0 + minute * 700, accuracy = 400f, at = minute * MIN)))

        run.send(Event.TimerFired(6 * MIN))
        assertEquals(Gps.OFF, run.state.gps)
        run.send(Event.TimerFired(SEC + 30 * MIN))

        assertEquals(good, run.reports.single().position)
        assertEquals(SEC + 30 * MIN, run.reports.single().at)
    }

    @Test
    fun `without any position yet a coarse fix is taken once, and a good one replaces it`() {
        val run = Run().send(Event.NewFix(fix(5_000.0, accuracy = 400f, at = SEC)))
        assertEquals(400f, run.reports.single().position.accuracy)

        run.send(Event.NewFix(fix(5_900.0, accuracy = 400f, at = 2 * SEC)))
        assertEquals(emptyList<Effect.Report>(), run.reports)

        run.send(Event.NewFix(fix(5_100.0, at = 3 * SEC)))
        assertEquals(10f, run.reports.single().position.accuracy)
    }

    @Test
    fun `a short detour and a turn are reported fix by fix`() {
        val run = onTheWay()
        for ((i, metres) in listOf(5_200.0, 5_400.0, 5_200.0).withIndex()) {
            run.send(Event.NewFix(fix(metres, accuracy = 60f, at = (i + 1) * MIN)))
            assertEquals(1, run.reports.size)
        }
    }
}
