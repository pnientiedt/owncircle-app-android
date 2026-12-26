package de.pnientiedt.owncircle.ui.map

import de.pnientiedt.owncircle.api.Segment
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
}
