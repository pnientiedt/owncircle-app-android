package de.pnientiedt.owncircle.domain

import de.pnientiedt.owncircle.api.Segment
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

/** How many calendar days others see, today included. */
private const val SHARED_DAYS = 30L

/** The oldest day of somebody else that may be asked for. */
fun oldestShared(today: LocalDate): LocalDate = today.minusDays(SHARED_DAYS - 1)

data class GeoPoint(val lat: Double, val lon: Double)

/**
 * The points of a way from the track of [timestamp, latitude, longitude] together with the last one
 * before and the first one after, since the track is thinned out.
 */
fun route(track: List<List<Double>>, from: Long, to: Long): List<GeoPoint> {
    val start = track.indexOfLast { it[0] <= from }.coerceAtLeast(0)
    val after = track.indexOfFirst { it[0] >= to }
    val end = if (after < 0) track.size else after + 1
    return track.subList(start, maxOf(start, end)).map { GeoPoint(it[1], it[2]) }
}

/** What the time column of an entry says; over the borders of the day there is no clock time. */
sealed interface EntryTime {
    data class Until(val at: Long) : EntryTime
    data class From(val at: Long) : EntryTime
    data class At(val at: Long) : EntryTime
}

fun entryTime(segment: Segment, dayFrom: Long, dayTo: Long, past: Boolean): EntryTime {
    val first = segment.from == dayFrom
    val last = past && segment.to == dayTo
    return when {
        first && !last -> EntryTime.Until(segment.to)
        last && !first -> EntryTime.From(segment.from)
        else -> EntryTime.At(segment.from)
    }
}

fun duration(millis: Long): String {
    val minutes = (millis / 60_000.0).roundToLong()
    val hours = minutes / 60
    return when {
        hours == 0L -> "$minutes min"
        minutes % 60 == 0L -> "$hours h"
        else -> "$hours h ${minutes % 60} min"
    }
}

/** How many places were visited and how far the ways were, in metres. */
fun dayTotals(segments: List<Segment>): Pair<Int, Int> {
    val places = segments.filter { it.kind == "stay" }.map { it.placeId ?: "${it.lat},${it.lon}" }.toSet().size
    return places to segments.sumOf { if (it.kind == "trip") it.meters ?: 0 else 0 }
}

/** How far beside a short segment a finger still hits it, in degrees. */
private const val REACH = 6f

/** The arc on the dial at or next to [degrees], or null if there is none near. */
fun segmentAt(arcs: List<Pair<Float, Float>>, degrees: Float): Int? {
    fun apart(a: Float, b: Float) = abs(a - b).let { min(it, 360 - it) }
    fun distance(arc: Pair<Float, Float>) =
        if (degrees in arc.first..arc.second) 0f else min(apart(degrees, arc.first), apart(degrees, arc.second))
    // The short ones first, so that a way is not lost beside a long stay.
    val inside = arcs.indices.filter { distance(arcs[it]) == 0f }.minByOrNull { arcs[it].second - arcs[it].first }
    if (inside != null) return inside
    return arcs.indices.filter { distance(arcs[it]) <= REACH }.minByOrNull { distance(arcs[it]) }
}
