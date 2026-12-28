package de.pnientiedt.owncircle.ui.map

import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.domain.member
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs

class MapLayoutTest {
    @Test
    fun `persons at the same spot stand next to each other, others stay where they are`() {
        val places = spread(listOf(100f to 100f, 101f to 100f, 400f to 50f), 50f)

        assertEquals(400f to 50f, places[2])
        assertTrue("$places", abs(places[0].first - places[1].first) >= 50f)
        assertEquals(places[0].second, places[1].second)
        // Around the common spot.
        assertEquals(100.5f, (places[0].first + places[1].first) / 2, 0.01f)
    }

    @Test
    fun `the day strip places segments by the time of day, gaps stay empty`() {
        val zone = ZoneId.of("Europe/Berlin")
        fun at(hour: Int) = LocalDateTime.of(2026, 6, 10, hour, 0).atZone(zone).toInstant().toEpochMilli()

        val parts = dayParts(
            listOf(
                Segment("stay", at(0), at(6), placeId = "home"),
                Segment("trip", at(6), at(12)),
                Segment("gap", at(12), at(18)),
                Segment("stay", at(18), at(21)),
            ),
            zone,
        )

        assertEquals(listOf("stay", "trip", "stay"), parts.map { it.kind })
        assertEquals(listOf(0f to 0.25f, 0.25f to 0.5f, 0.75f to 0.875f), parts.map { it.start to it.end })
        assertEquals("home", parts[0].placeId)
    }

    private val home = Segment("stay", 100, 200, "home", lat = 1.0, lon = 2.0)

    @Test
    fun `the way starts at the last stay and leaves out positions from before`() {
        val trail = listOf(Fix(150, 9.0, 9.0), Fix(250, 1.1, 2.1), Fix(300, 1.2, 2.2))

        assertEquals(
            listOf(GeoPoint(1.0, 2.0), GeoPoint(1.1, 2.1), GeoPoint(1.2, 2.2)),
            wayPoints(listOf(Segment("stay", 0, 50, lat = 5.0, lon = 5.0), home), trail),
        )
    }

    @Test
    fun `without a stay the way is what was seen, and one point is no way`() {
        assertEquals(listOf(GeoPoint(1.1, 2.1), GeoPoint(1.2, 2.2)), wayPoints(emptyList(), listOf(Fix(1, 1.1, 2.1), Fix(2, 1.2, 2.2))))
        assertEquals(emptyList<GeoPoint>(), wayPoints(emptyList(), listOf(Fix(1, 1.1, 2.1))))
    }

    @Test
    fun `a trail ends at a place and starts anew there, and repeats count once`() {
        var trail = trail(emptyList(), member(lastSeen = 1, latitude = 1.0, longitude = 1.0))
        trail = trail(trail, member(lastSeen = 2, latitude = 2.0, longitude = 2.0))
        trail = trail(trail, member(lastSeen = 2, latitude = 2.0, longitude = 2.0))
        assertEquals(listOf(Fix(1, 1.0, 1.0), Fix(2, 2.0, 2.0)), trail)

        trail = trail(trail, member(lastSeen = 3, place = "Home", latitude = 3.0, longitude = 3.0))
        assertEquals(listOf(Fix(3, 3.0, 3.0)), trail)
    }

    @Test
    fun `below the markers there is room for their words and the source of the map`() {
        // With large text: a sheet of half the map, a source of two lines.
        val fit = fitPadding(height = 754f, top = 120f, bottom = 380f, credit = 38f, fontScale = 2f)

        assertTrue("$fit", fit.bottom - 380f >= 38f + 90f)
        assertTrue("$fit", fit.top - 120f >= 30f)
        assertTrue("$fit", 754f - fit.top - fit.bottom >= 48f)
    }

    @Test
    fun `on a low map what lies over it stays clear and only the room around the markers shrinks`() {
        val fit = fitPadding(height = 600f, top = 120f, bottom = 330f, credit = 38f, fontScale = 2f)

        assertTrue("$fit", fit.top >= 120f && fit.bottom >= 330f)
        assertTrue("$fit", 600f - fit.top - fit.bottom >= 47.9f)
    }
}
