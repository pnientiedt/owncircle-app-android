package de.pnientiedt.owncircle.domain

import java.time.Instant
import java.time.ZoneId

/** Degrees on the 24 hour dial by the wall clock: 0 = midnight at the top, clockwise. */
fun arc(from: Long, to: Long, zone: ZoneId): Pair<Float, Float> {
    fun degrees(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalTime().toSecondOfDay() / 240f
    val start = degrees(from)
    val end = degrees(to)
    // Midnight at the end of a segment is the full turn.
    if (end == 0f && to > from) return start to 360f
    // In the doubled hour in autumn the clock runs back: then only a line is left.
    return start to maxOf(start, end)
}
