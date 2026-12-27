package de.pnientiedt.owncircle.ui.map

import de.pnientiedt.owncircle.api.Segment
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
