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
 * shrinks, never what is covered. Several [persons] may end up in one bubble: room for that above,
 * which shrinks last, and for its [lines] of words below.
 */
fun fitPadding(
    height: Float,
    top: Float,
    bottom: Float,
    credit: Float,
    fontScale: Float,
    persons: Int = 1,
    lines: Int = 1,
): FitPadding {
    val scale = fontScale.coerceAtLeast(1f)
    val shared = persons > 1
    val above = if (shared) bubbleSize(persons).second + DOTS_GAP else 40f
    var below = credit + 36 + 32 * scale
    if (shared) below = maxOf(below, credit + DOT_GAP + lines.coerceAtMost(3) * (18 * scale + 10))
    val room = (height - top - bottom - LEAST_FREE).coerceAtLeast(0f)
    if (above + below <= room) return FitPadding(top + above, bottom + below)
    if (shared) {
        val kept = above.coerceAtMost(room)
        return FitPadding(top + kept, bottom + room - kept)
    }
    val share = room / (above + below)
    return FitPadding(top + above * share, bottom + below * share)
}

/** The ring of a single person, and the smaller one in a bubble, in dp. */
const val RING = 58f
const val BUBBLE_RING = 44f
const val BUBBLE_PADDING = 6f
const val BUBBLE_SPACING = 4f

/** The tip below a bubble. */
const val TIP = 8f

/** From a dot to the bubble above it and to the words below it. */
const val DOT_GAP = 14f

/** Above several dots the bubble stands a little higher, so that the tip stays clear of them. */
private const val DOTS_GAP = 18f

fun gapAbove(same: Boolean): Float = if (same) DOT_GAP else DOTS_GAP

/** Positions closer than this on screen are one place, shown by one dot. */
private const val SAME_PLACE = 6f

/** The persons of each row of a bubble: up to three in one, four as two by two, else three per row. */
fun bubbleRows(count: Int): List<Int> =
    if (count == 4) listOf(2, 2) else List((count + 2) / 3) { minOf(3, count - it * 3) }

/** The width and height of a bubble in dp, without its tip. */
fun bubbleSize(count: Int): Pair<Float, Float> {
    val rows = bubbleRows(count)
    fun side(rings: Int) = 2 * BUBBLE_PADDING + rings * BUBBLE_RING + (rings - 1) * BUBBLE_SPACING
    return side(rows.max()) to side(rows.size)
}

/** Where on screen a bubble belongs: the middle of its persons, and how high and low they reach. */
data class Spot(val x: Float, val top: Float, val bottom: Float, val same: Boolean)

fun spot(points: List<Pair<Float, Float>>, unit: Float = 1f): Spot {
    val xs = points.map { it.first }
    val ys = points.map { it.second }
    val same = points.indices.all { i ->
        points.indices.all { j -> hypot(xs[i] - xs[j], ys[i] - ys[j]) < SAME_PLACE * unit }
    }
    return Spot((xs.min() + xs.max()) / 2, ys.min(), ys.max(), same)
}

/**
 * Who shares a bubble, as indices into [points], the screen positions in their fixed order. Rings of
 * size [ring] that touch belong together, also in a chain; whoever the bubble would then cover is
 * taken in. [unit] turns dp into pixels of the screen.
 */
fun groups(points: List<Pair<Float, Float>>, ring: Float, unit: Float = 1f): List<List<Int>> {
    var groups = points.indices.map { listOf(it) }

    fun rect(group: List<Int>): FloatArray {
        val at = spot(group.map { points[it] }, unit)
        val (width, height) = bubbleSize(group.size)
        val bottom = at.top - gapAbove(at.same) * unit
        return floatArrayOf(at.x - width * unit / 2, bottom - height * unit, at.x + width * unit / 2, bottom)
    }

    /** The ring of a single person reaches into the rectangle. */
    fun reaches(index: Int, rect: FloatArray): Boolean {
        val (x, y) = points[index]
        return hypot(x - x.coerceIn(rect[0], rect[2]), y - y.coerceIn(rect[1], rect[3])) < ring * unit / 2
    }

    fun touch(a: List<Int>, b: List<Int>): Boolean = a.any { i ->
        b.any { j -> hypot(points[i].first - points[j].first, points[i].second - points[j].second) <= ring * unit }
    }

    fun covers(a: List<Int>, b: List<Int>): Boolean {
        if (a.size < 2) return b.size > 1 && covers(b, a)
        val bubble = rect(a)
        if (b.size < 2) return reaches(b.single(), bubble)
        val other = rect(b)
        return bubble[0] < other[2] && other[0] < bubble[2] && bubble[1] < other[3] && other[1] < bubble[3]
    }

    fun merge(belong: (List<Int>, List<Int>) -> Boolean) {
        var i = 0
        while (i < groups.size) {
            val other = (i + 1 until groups.size).firstOrNull { belong(groups[i], groups[it]) }
            if (other == null) {
                i++
            } else {
                val merged = (groups[i] + groups[other]).sorted()
                groups = groups.filterIndexed { index, _ -> index != i && index != other }.toMutableList()
                    .apply { add(i, merged) }
                i = 0
            }
        }
    }

    merge(::touch)
    merge(::covers)
    return groups
}

/** The persons in the order of the circle, whoever it does not know after that by name. */
fun <T> inCircleOrder(persons: List<T>, circle: List<String>, id: (T) -> String, name: (T) -> String): List<T> {
    val order = circle.withIndex().associate { it.value to it.index }
    return persons.sortedWith(
        compareBy<T> { order[id(it)] ?: Int.MAX_VALUE }.thenBy { name(it) }.thenBy { id(it) },
    )
}

/** The words a person has on the map. */
data class Words(val name: String, val text: String, val stale: Boolean)

/** A line below a bubble; without [names] it speaks of the others. */
data class CaptionLine(val text: String, val names: List<String> = emptyList())

/**
 * Equal words once. The most frequent stand without name, the others below with names. Of equally
 * frequent ones the first counts, and words about a stale report are never left without a name.
 */
fun captionLines(persons: List<Words>): List<CaptionLine> {
    val texts = persons.filter { it.text.isNotEmpty() }.groupBy { it.text }.values.toList()
    // Stable: equals stay in the order of the persons.
    val sorted = texts.sortedWith(compareByDescending<List<Words>> { it.size }.thenBy { it.first().stale })
    val first = sorted.firstOrNull() ?: return emptyList()
    val common = first.takeUnless { first.first().stale && sorted.getOrNull(1)?.size == first.size }
    return sorted.map { same ->
        CaptionLine(same.first().text, if (same === common) emptyList() else same.map { it.name })
    }
}
