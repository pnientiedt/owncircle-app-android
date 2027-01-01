package de.pnientiedt.owncircle.domain

import de.pnientiedt.owncircle.api.MemberState
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

private const val MIN = 60_000L
private const val NOW = 100_000_000L

fun member(
    personId: String = "p",
    name: String = "Anna",
    lastSeen: Long? = NOW,
    place: String? = null,
    sharing: Boolean = true,
    latitude: Double? = 10.0,
    longitude: Double? = 20.0,
    distanceHome: Int? = null,
    placeSince: Long? = null,
    heading: Double? = null,
    battery: Int? = null,
    accuracy: Float? = null,
) = MemberState(
    personId, name, latitude, longitude, accuracy, place, distanceHome, lastSeen, battery, sharing, placeSince, heading,
)

class PersonStateTest {
    @Test
    fun `60 minutes exactly is not stale, one millisecond more is`() {
        assertEquals(PersonState.MOVING, personState(member(lastSeen = NOW - 105 * MIN / 2), NOW))
        assertEquals(PersonState.MOVING, personState(member(lastSeen = NOW - 60 * MIN), NOW))
        assertEquals(PersonState.STALE, personState(member(lastSeen = NOW - 60 * MIN - 1), NOW))
        assertEquals(PersonState.STALE, personState(member(lastSeen = null), NOW))
    }

    @Test
    fun `not sharing beats stale, stale beats at a place`() {
        assertEquals(PersonState.OFF, personState(member(sharing = false, lastSeen = 0), NOW))
        assertEquals(PersonState.STALE, personState(member(place = "Home", lastSeen = 0), NOW))
        assertEquals(PersonState.PLACE, personState(member(place = "Home"), NOW))
    }

    private val berlin = ZoneId.of("Europe/Berlin")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(berlin).toInstant().toEpochMilli()

    @Test
    fun `the arc goes by the wall clock, midnight at the top, also when the clocks change`() {
        for (day in listOf("2026-06-10", "2026-03-29", "2026-10-25")) {
            assertEquals(day, 90f to 180f, arc(at("${day}T06:00:00"), at("${day}T12:00:00"), berlin))
        }
        assertEquals(270f to 360f, arc(at("2026-06-10T18:00:00"), at("2026-06-11T00:00:00"), berlin))
    }

    @Test
    fun `the initial is the first whole character, in capitals`() {
        assertEquals("👩‍🚀", initial("👩‍🚀 Anna"))
        assertEquals("Ö", initial("  özlem"))
        assertEquals("?", initial("   "))
    }

    @Test
    fun `distances in metres below a kilometre, then in kilometres the way the language writes them`() {
        assertEquals("850 m", distance(850, Locale.GERMAN))
        assertEquals("3,2 km", distance(3_200, Locale.GERMAN))
        assertEquals("3.2 km", distance(3_200, Locale.ENGLISH))
    }
}
