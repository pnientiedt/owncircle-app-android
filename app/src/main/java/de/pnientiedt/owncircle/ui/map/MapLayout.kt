package de.pnientiedt.owncircle.ui.map

import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.domain.arc
import java.time.ZoneId
import kotlin.math.hypot

/** A part of the day strip, from [start] to [end] as fractions of 24 hours. */
data class DayPart(val kind: String, val start: Float, val end: Float, val placeId: String?, val from: Long = 0)

/** Times without data are left out. */
fun dayParts(segments: List<Segment>, zone: ZoneId): List<DayPart> = segments.filter { it.kind != "gap" }.map {
    val (start, end) = arc(it.from, it.to, zone)
    DayPart(it.kind, start / 360, end / 360, it.placeId, it.from)
}

/** Screen points closer than half a marker are put side by side around their middle. */
fun spread(points: List<Pair<Float, Float>>, size: Float): List<Pair<Float, Float>> {
    val result = points.toMutableList()
    val left = points.indices.toMutableList()
    while (left.isNotEmpty()) {
        val first = points[left.first()]
        val group = left.filter { hypot(points[it].first - first.first, points[it].second - first.second) < size / 2 }
        left.removeAll(group)
        if (group.size < 2) continue
        val x = group.map { points[it].first }.average().toFloat()
        val y = group.map { points[it].second }.average().toFloat()
        group.forEachIndexed { index, point -> result[point] = x + (index - (group.size - 1) / 2f) * size to y }
    }
    return result
}

/** A position somebody was seen at while the map was visible. */
data class Fix(val at: Long, val lat: Double, val lon: Double)

private const val TRAIL_LENGTH = 2000

/** The positions since the last place, with [member] as the newest; at a place the trail starts anew. */
fun trail(known: List<Fix>, member: MemberState): List<Fix> {
    val at = member.lastSeen
    val lat = member.latitude
    val lon = member.longitude
    if (!member.sharing || at == null || lat == null || lon == null) return emptyList()
    val fix = Fix(at, lat, lon)
    if (member.place != null) return listOf(fix)
    if (known.isNotEmpty() && known.last().at >= at) return known
    return (known + fix).takeLast(TRAIL_LENGTH)
}

/**
 * The way since the last stay: from where that was, as the day loaded anyway says, over what was seen
 * live since. Nothing is asked for.
 */
fun wayPoints(today: List<Segment>, trail: List<Fix>): List<GeoPoint> {
    val stay = today.lastOrNull { it.kind == "stay" && it.lat != null && it.lon != null }
    val since = trail.filter { stay == null || it.at > stay.to }.map { GeoPoint(it.lat, it.lon) }
    val from = stay?.let { GeoPoint(it.lat!!, it.lon!!) }
    val points = listOfNotNull(from) + since
    return if (points.size < 2) emptyList() else points
}

/** How much of the map, in dp, is kept free of persons at its top and bottom. */
data class FitPadding(val top: Float, val bottom: Float)

/** Left of the map for the persons themselves, however much lies over it. */
private const val LEAST_FREE = 48f

/**
 * What keeps every person in sight and clear of what lies over a map of [height]: the [top] and
 * [bottom] that are covered, above a marker its own half, below it its words, which grow with the
 * text, and the [credit] for the map. If that is more than there is, the room around the markers
 * shrinks, never what is covered.
 */
fun fitPadding(height: Float, top: Float, bottom: Float, credit: Float, fontScale: Float): FitPadding {
    val above = 40f
    val below = credit + 36 + 32 * fontScale.coerceAtLeast(1f)
    val room = (height - top - bottom - LEAST_FREE).coerceAtLeast(0f)
    val share = if (above + below > room) room / (above + below) else 1f
    return FitPadding(top + above * share, bottom + below * share)
}
