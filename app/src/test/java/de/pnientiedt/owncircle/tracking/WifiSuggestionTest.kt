package de.pnientiedt.owncircle.tracking

import de.pnientiedt.owncircle.tracking.Places.fix
import de.pnientiedt.owncircle.tracking.Places.home
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val MIN = 60_000L
private const val DAY = 24 * 60 * MIN

/** At a place without wifi the connected one travels with a report that is due anyway. */
class WifiSuggestionTest {
    private val engine = TrackingEngine(TrackingConfig())
    private val work = home("work").copy(name = "Work", wifis = emptyList())
    private val guest = WifiId("Guest-Net", "cc:00:00:00:00:03")

    private var state = TrackingState()

    private fun send(event: Event): List<Effect> {
        val (next, effects) = engine.handle(state, event)
        state = next
        return effects
    }

    private fun reports(event: Event) = send(event).filterIsInstance<Effect.Report>()

    /** Sharing and resting at the places, all at the same spot. */
    private fun atPlaces(vararg places: Place) {
        send(Event.PlacesChanged(places.toList(), 0))
        send(Event.SharingOn(0))
        send(Event.NewFix(fix(0.0, at = 0)))
        send(Event.NewFix(fix(0.0, at = 5 * MIN)))
    }

    private fun heartbeat(): Effect.Report = reports(Event.TimerFired(state.heartbeatAt!!)).single()

    @Test
    fun `connecting sends nothing and asks for no position, the next report carries the wifi`() {
        atPlaces(work)

        val effects = send(Event.WifiConnected(guest, 6 * MIN))

        assertEquals(emptyList<Effect.Report>(), effects.filterIsInstance<Effect.Report>())
        assertEquals(emptyList<Effect.SetGps>(), effects.filterIsInstance<Effect.SetGps>())
        assertEquals(guest, heartbeat().wifi)
    }

    @Test
    fun `each wifi and place goes along once a day`() {
        atPlaces(work)
        send(Event.WifiConnected(guest, 6 * MIN))

        assertEquals(guest, heartbeat().wifi)
        assertNull(heartbeat().wifi)

        val other = WifiId("Other-Net", "cc:00:00:00:00:04")
        send(Event.WifiConnected(other, state.heartbeatAt!! - MIN))
        assertEquals(other, heartbeat().wifi)

        send(Event.WifiConnected(guest, state.heartbeatAt!! - MIN))
        assertNull(heartbeat().wifi)
        assertEquals(guest, reports(Event.TimerFired(DAY + 10 * MIN)).single().wifi)
    }

    @Test
    fun `switching sharing off and on does not send it a second time`() {
        atPlaces(work)
        send(Event.WifiConnected(guest, 6 * MIN))
        heartbeat()

        assertNull(reports(Event.SharingOff(40 * MIN)).single().wifi)
        send(Event.SharingOn(41 * MIN))
        send(Event.WifiConnected(guest, 42 * MIN))
        send(Event.NewFix(fix(0.0, at = 43 * MIN)))
        send(Event.NewFix(fix(0.0, at = 50 * MIN)))

        assertNull(heartbeat().wifi)
    }

    @Test
    fun `nothing at a place that has a wifi, nor where there is no place`() {
        atPlaces(home())
        send(Event.WifiConnected(guest, 6 * MIN))
        assertNull(heartbeat().wifi)

        state = TrackingState()
        atPlaces()
        send(Event.WifiConnected(guest, 6 * MIN))
        assertNull(heartbeat().wifi)
    }

    @Test
    fun `a lost wifi is not sent any more`() {
        atPlaces(work)
        send(Event.WifiConnected(guest, 6 * MIN))
        send(Event.WifiLost(7 * MIN))
        send(Event.TimerFired(state.checkUntil ?: 8 * MIN))

        assertNull(heartbeat().wifi)
    }
}
