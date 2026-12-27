package de.pnientiedt.owncircle.domain

import de.pnientiedt.owncircle.api.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HistoryTest {
    private val hour = 3_600_000L

    @Test
    fun `others see today and the 29 days before`() {
        assertEquals(LocalDate.parse("2026-11-28"), oldestShared(LocalDate.parse("2026-12-27")))
    }

    @Test
    fun `a way is drawn with the last point before it and the first after it`() {
        val track = listOf(0L, 10L, 20L, 30L, 40L).map { listOf(it.toDouble(), it + 0.1, it + 0.2) }

        assertEquals(listOf(10.1, 20.1, 30.1), route(track, 15, 25).map { it.lat })
        assertEquals(listOf(20.2, 30.2), route(track, 20, 30).map { it.lon })
    }

    @Test
    fun `the times of an entry, over the borders of the day there is no clock time`() {
        fun stay(from: Long, to: Long) = Segment("stay", from, to)

        assertEquals(EntryTime.Until(8 * hour), entryTime(stay(0, 8 * hour), 0, 24 * hour, past = true))
        assertEquals(EntryTime.From(17 * hour), entryTime(stay(17 * hour, 24 * hour), 0, 24 * hour, past = true))
        assertEquals(EntryTime.At(9 * hour), entryTime(stay(9 * hour, 10 * hour), 0, 24 * hour, past = true))
        // Today the last entry has not ended.
        assertEquals(EntryTime.At(17 * hour), entryTime(stay(17 * hour, 20 * hour), 0, 20 * hour, past = false))
    }

    @Test
    fun `durations in hours and minutes`() {
        assertEquals("25 min", duration(25 * 60_000))
        assertEquals("8 h", duration(8 * hour))
        assertEquals("8 h 15 min", duration(8 * hour + 15 * 60_000))
    }

    @Test
    fun `the sum of a day counts each place once and the way of all trips`() {
        val segments = listOf(
            Segment("stay", 0, 1, placeId = "home"),
            Segment("trip", 1, 2, meters = 14_000),
            Segment("stay", 2, 3, lat = 1.0, lon = 2.0),
            Segment("trip", 3, 4, meters = 9_000),
            Segment("stay", 4, 5, placeId = "home"),
            Segment("gap", 5, 6),
        )

        assertEquals(2 to 23_000, dayTotals(segments))
    }

    @Test
    fun `a tap on the ring hits the segment at that angle, a little beside it too`() {
        val arcs = listOf(0f to 90f, 90f to 91f, 180f to 270f)

        assertEquals(0, segmentAt(arcs, 45f))
        assertEquals(1, segmentAt(arcs, 90.5f))
        assertEquals(1, segmentAt(arcs, 94f))
        assertEquals(2, segmentAt(arcs, 270f))
        assertEquals(0, segmentAt(arcs, 358f))
        assertNull(segmentAt(arcs, 135f))
    }
}
