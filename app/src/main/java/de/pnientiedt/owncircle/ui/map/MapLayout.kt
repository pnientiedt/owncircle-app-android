package de.pnientiedt.owncircle.ui.map

import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.domain.PersonState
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
 * which shrinks last, and below for its [words], as high as they are on screen. With large text they
 * are wide enough to reach under the button that shows all, so they stay above it too.
 */
fun fitPadding(
    height: Float,
    top: Float,
    bottom: Float,
    credit: Float,
    fontScale: Float,
    persons: Int = 1,
    words: Float = 0f,
): FitPadding {
    val scale = fontScale.coerceAtLeast(1f)
    val shared = persons > 1
    val above = if (shared) bubbleSize(persons).second + DOTS_GAP else 40f
    var below = credit + 36 + 32 * scale
    if (shared) {
        val covered = if (scale > 1.3f) maxOf(credit + 4, BUTTON) else credit
        below = maxOf(below, covered + DOT_GAP + words)
    }
    val room = (height - top - bottom - LEAST_FREE).coerceAtLeast(0f)
    if (above + below <= room) return FitPadding(top + above, bottom + below)
    if (shared) {
        val kept = above.coerceAtMost(room)
        return FitPadding(top + kept, bottom + room - kept)
    }
    val share = room / (above + below)
    return FitPadding(top + above * share, bottom + below * share)
}

/** How much room the persons need: at the [side]s, and what [fitPadding] says for top and bottom. */
data class RoomForPersons(val side: Float, val top: Float, val bottom: Float)

/** The width and height in dp of a line of words that is at most [most] wide, wrapped as it will be. */
typealias Measure = (text: String, most: Float) -> Pair<Float, Float>

/** The words below a ring and below a bubble are no wider, in dp. */
const val LABEL_MOST = 180f
const val WORDS_MOST = 280f

/** The sizes of the lines below [persons], alone or sharing a bubble. */
fun wordSizes(persons: List<MapPerson>, words: Measure): List<Pair<Float, Float>> =
    if (persons.size == 1) {
        persons.filter { it.caption.isNotEmpty() }.map { words(it.caption, LABEL_MOST) }
    } else {
        captionLines(persons.map { it.words() }).map { words(it.shown, WORDS_MOST) }
    }

/**
 * The room for [persons] on a map of [height] that is covered by [top] and [bottom]: for the bubble
 * they would share and the words below it, and at the sides for the widest words there may be.
 */
fun roomFor(
    persons: List<MapPerson>,
    top: Float,
    bottom: Float,
    height: Float,
    credit: Float,
    fontScale: Float,
    words: Measure,
): RoomForPersons {
    if (persons.size < 2) {
        val fit = fitPadding(height, top, bottom, credit, fontScale)
        return RoomForPersons(56f, fit.top, fit.bottom)
    }
    val shared = wordSizes(persons, words)
    val high = shared.map { it.second }.sum() + WORD_SPACING * (shared.size - 1).coerceAtLeast(0)
    val fit = fitPadding(height, top, bottom, credit, fontScale, persons.size, high)
    val widest = (shared + persons.flatMap { wordSizes(listOf(it), words) }).maxOfOrNull { it.first } ?: 0f
    // Half of the widest there may be: the bubble they could share or words.
    val side = maxOf(56f, bubbleSize(persons.size).first / 2 + 4, widest / 2 + 4)
    return RoomForPersons(side, fit.top, fit.bottom)
}

/** The ring of a single person, and the smaller one in a bubble, in dp. */
const val RING = 58f
const val BUBBLE_RING = 44f
const val BUBBLE_PADDING = 6f
const val BUBBLE_SPACING = 4f

/** Between the lines of words below a bubble. */
const val WORD_SPACING = 4f

/** How far the button that shows all reaches up from the sheet. */
private const val BUTTON = 76f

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
 * size [ring] that touch belong together, also in a chain. Then whoever's bubble lies over the ring
 * or the words of a single person, or over another bubble, its persons or its words, and bubbles
 * whose words lie over each other. [words] gives the width and height in dp of every line below a
 * group. The outcome does not depend on the order of the persons. [unit] turns dp into pixels.
 */
fun groups(
    points: List<Pair<Float, Float>>,
    ring: Float,
    unit: Float = 1f,
    words: (List<Int>) -> List<Pair<Float, Float>> = { emptyList() },
): List<List<Int>> {
    var groups = points.indices.map { listOf(it) }

    /** What a group covers on screen: its bubble, unless it is one ring, and each line of its words. */
    class Drawn(val bubble: FloatArray?, val words: List<FloatArray>)

    fun drawn(group: List<Int>): Drawn {
        val at = spot(group.map { points[it] }, unit)
        val bubble = if (group.size > 1) {
            val (width, height) = bubbleSize(group.size)
            val bottom = at.top - gapAbove(at.same) * unit
            floatArrayOf(at.x - width * unit / 2, bottom - height * unit, at.x + width * unit / 2, bottom)
        } else {
            null
        }
        // Below the ring of one person, or below the lowest dot.
        var top = at.bottom + if (group.size > 1) DOT_GAP * unit else (ring / 2 + WORD_SPACING) * unit
        val lines = words(group).map { (width, height) ->
            floatArrayOf(at.x - width * unit / 2, top, at.x + width * unit / 2, top + height * unit)
                .also { top += (height + WORD_SPACING) * unit }
        }
        return Drawn(bubble, lines)
    }

    fun overlap(a: FloatArray, b: FloatArray) = a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]

    /** The ring of a single person reaches into the rectangle. */
    fun reaches(index: Int, rect: FloatArray): Boolean {
        val (x, y) = points[index]
        return hypot(x - x.coerceIn(rect[0], rect[2]), y - y.coerceIn(rect[1], rect[3])) < ring * unit / 2
    }

    fun touch(a: List<Int>, b: List<Int>): Boolean = a.any { i ->
        b.any { j -> hypot(points[i].first - points[j].first, points[i].second - points[j].second) <= ring * unit }
    }

    /** The bubble of [a] lies over the bubble of [b], over where its persons are or over its words. */
    fun hides(a: Drawn, b: Drawn, persons: List<Int>): Boolean {
        val bubble = a.bubble ?: return false
        return b.bubble?.let { overlap(bubble, it) } == true ||
            persons.any { reaches(it, bubble) } ||
            b.words.any { overlap(bubble, it) }
    }

    fun covers(a: List<Int>, b: List<Int>): Boolean {
        if (a.size < 2 && b.size < 2) return false
        val one = drawn(a)
        val other = drawn(b)
        return hides(one, other, b) || hides(other, one, a) ||
            a.size > 1 && b.size > 1 && one.words.any { line -> other.words.any { overlap(line, it) } }
    }

    /** All that belong to each other at once, so that no order matters; again until nothing changes. */
    fun merge(belong: (List<Int>, List<Int>) -> Boolean) {
        do {
            var clusters = emptyList<List<List<Int>>>()
            groups.forEach { group ->
                val (linked, rest) = clusters.partition { cluster -> cluster.any { belong(it, group) } }
                clusters = rest + listOf(linked.flatten() + listOf(group))
            }
            val before = groups.size
            groups = clusters.map { it.flatten().sorted() }.sortedBy { it.first() }
        } while (groups.size < before)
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
data class CaptionLine(val text: String, val names: List<String> = emptyList()) {
    val shown: String get() = if (names.isEmpty()) text else "${names.joinToString()}: $text"
}

fun MapPerson.words() = Words(name, caption, state == PersonState.STALE)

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
