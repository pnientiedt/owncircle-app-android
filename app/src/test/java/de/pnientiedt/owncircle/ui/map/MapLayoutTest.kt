package de.pnientiedt.owncircle.ui.map

import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.domain.member
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MapLayoutTest {
    // The web app is tested with the same cases, with the same numbers (web/test/bubble.test.ts).

    /** Every group has [lines] of words below it, each as wide and high as given. */
    private fun sharing(vararg points: Pair<Float, Float>, lines: List<Pair<Float, Float>> = listOf(80f to 24f)) =
        groups(points.toList(), ring = 58f) { lines }

    private val two = listOf(listOf(0, 1), listOf(2, 3))
    private val all = listOf(listOf(0, 1, 2, 3))

    private fun pairs(x: Float, y: Float, lines: List<Pair<Float, Float>>) =
        sharing(0f to 0f, 0f to 0f, x to y, x to y, lines = lines)

    @Test
    fun `a bubble never covers a second line of words`() {
        val lines = listOf(80f to 24f, 80f to 24f)

        assertEquals(all, pairs(0f, 110f, lines))
        assertEquals(all, pairs(0f, 135f, lines))
        assertEquals(two, pairs(0f, 136f, lines))
    }

    @Test
    fun `a bubble never covers words that are wider than a bubble`() {
        val lines = listOf(210f to 24f)

        assertEquals(all, pairs(110f, 60f, lines))
        assertEquals(all, pairs(156f, 60f, lines))
        assertEquals(two, pairs(157f, 60f, lines))
        assertEquals(all, pairs(-156f, 60f, lines))
        assertEquals(two, pairs(-157f, 60f, lines))
    }

    @Test
    fun `with large text the higher words are kept clear as well`() {
        val lines = listOf(80f to 44f)

        assertEquals(all, pairs(0f, 127f, lines))
        assertEquals(two, pairs(0f, 128f, lines))
    }

    @Test
    fun `the words of two bubbles side by side never lie over each other`() {
        val lines = listOf(210f to 24f)

        assertEquals(all, pairs(209f, 0f, lines))
        assertEquals(two, pairs(210f, 0f, lines))
    }

    @Test
    fun `a bubble never covers the words under a single ring`() {
        // Below it: the ring is well clear, its words are not.
        assertEquals(listOf(listOf(0, 1, 2)), sharing(0f to 0f, 0f to 126f, 0f to 126f))
        assertEquals(listOf(listOf(0), listOf(1, 2)), sharing(0f to 0f, 0f to 127f, 0f to 127f))
        // Beside it.
        assertEquals(listOf(listOf(0, 1, 2)), sharing(91f to -100f, 0f to 0f, 0f to 0f))
        assertEquals(listOf(listOf(0), listOf(1, 2)), sharing(92f to -100f, 0f to 0f, 0f to 0f))
        assertEquals(listOf(listOf(0, 1, 2)), sharing(-91f to -100f, 0f to 0f, 0f to 0f))
        assertEquals(listOf(listOf(0), listOf(1, 2)), sharing(-92f to -100f, 0f to 0f, 0f to 0f))
    }

    @Test
    fun `rings that touch share a bubble, others stay alone`() {
        assertEquals(listOf(listOf(0, 1)), sharing(0f to 0f, 58f to 0f))
        assertEquals(listOf(listOf(0), listOf(1)), sharing(0f to 0f, 58.5f to 0f))
        assertEquals(listOf(listOf(0, 2), listOf(1)), sharing(100f to 100f, 400f to 50f, 101f to 100f))
    }

    @Test
    fun `a bubble never covers where the persons of another one are, nor the words there`() {
        assertEquals(listOf(listOf(0, 1, 2, 3)), sharing(0f to 0f, 0f to 0f, 0f to 65f, 0f to 65f))
        assertEquals(listOf(listOf(0, 1, 2, 3)), sharing(0f to 0f, 0f to 0f, 0f to 100f, 0f to 100f))
        assertEquals(listOf(listOf(0, 1), listOf(2, 3)), sharing(0f to 0f, 0f to 0f, 0f to 110f, 0f to 110f))
    }

    @Test
    fun `who shares a bubble does not depend on the order of the persons`() {
        val points = listOf(0f to 0f, 0f to 0f, 0f to 65f, 0f to 65f, 120f to 30f, 200f to -40f, 260f to -40f)
        fun places(order: List<Int>) = groups(order.map { points[it] }, ring = 58f) { listOf(80f to 24f) }
            .map { group -> group.map { order[it] }.toSet() }.toSet()

        val expected = places(points.indices.toList())
        listOf(points.indices.reversed(), listOf(6, 2, 4, 0, 5, 3, 1), listOf(3, 5, 1, 6, 0, 4, 2)).forEach {
            assertEquals(expected, places(it.toList()))
        }
    }

    @Test
    fun `rings that touch in a chain are one group`() {
        assertEquals(listOf(listOf(0, 1, 2)), sharing(0f to 0f, 100f to 0f, 50f to 0f))
    }

    @Test
    fun `a ring the bubble would cover is taken in, and again until none is covered`() {
        // The bubble of the first two lies from 14 to 70 above them; the third is more than a ring away.
        assertEquals(listOf(listOf(0, 1, 2), listOf(3)), sharing(0f to 0f, 10f to 0f, 5f to -60f, 300f to 0f))
        // The bubble of three then reaches the fourth.
        assertEquals(listOf(listOf(0, 1, 2, 3)), sharing(0f to 0f, 10f to 0f, 5f to -60f, 5f to -130f))
        // Beside the bubble, not under it: a ring of its own.
        assertEquals(listOf(listOf(0, 1), listOf(2)), sharing(0f to 0f, 10f to 0f, 90f to -42f))
    }

    @Test
    fun `bubbles that would cover each other become one`() {
        // Rings of the two pairs do not touch, but their bubbles of 104 overlap.
        assertEquals(listOf(listOf(0, 1, 2, 3)), sharing(0f to 0f, 0f to 0f, 90f to 0f, 90f to 0f))
    }

    @Test
    fun `dp are turned into the pixels of the screen`() {
        assertEquals(listOf(listOf(0, 1)), groups(listOf(0f to 0f, 174f to 0f), ring = 58f, unit = 3f))
        assertEquals(listOf(listOf(0), listOf(1)), groups(listOf(0f to 0f, 175f to 0f), ring = 58f, unit = 3f))
    }

    @Test
    fun `up to three in a row, four as two by two, from five at most three in a row`() {
        assertEquals(
            listOf(listOf(2), listOf(3), listOf(2, 2), listOf(3, 2), listOf(3, 3), listOf(3, 3, 1)),
            (2..7).map { bubbleRows(it) },
        )
        assertEquals(
            listOf(104f to 56f, 152f to 56f, 104f to 104f, 152f to 104f, 152f to 104f, 152f to 152f),
            (2..7).map { bubbleSize(it) },
        )
    }

    @Test
    fun `the order in a bubble is that of the circle, not of position or report`() {
        val order = listOf("c", "a", "b")
        val people = listOf("x" to "Zoe", "a" to "Anna", "b" to "Ben", "y" to "Yan", "c" to "Cem")

        assertEquals(
            listOf("c", "a", "b", "y", "x"),
            inCircleOrder(people, order, { it.first }, { it.second }).map { it.first },
        )
    }

    @Test
    fun `the tip points to the middle, one dot for one place and else one for each`() {
        val one = spot(listOf(10f to 20f, 13f to 24f))
        assertEquals(Spot(11.5f, 20f, 24f, same = true), one)

        val apart = spot(listOf(0f to 30f, 40f to 10f, 20f to 50f))
        assertEquals(Spot(20f, 10f, 50f, same = false), apart)
        assertEquals(false, spot(listOf(0f to 0f, 6f to 0f)).same)
    }

    private fun words(name: String, text: String, stale: Boolean = false) = Words(name, text, stale)

    private fun lines(vararg words: Words) = captionLines(words.toList())

    private fun line(text: String, vararg names: String) = CaptionLine(text, names.toList())

    @Test
    fun `equal words stand once`() {
        assertEquals(listOf(line("Zuhause")), lines(words("P", "Zuhause"), words("S", "Zuhause")))
    }

    @Test
    fun `the most frequent words stand without name, others below with names`() {
        assertEquals(
            listOf(line("Zuhause"), line("seit 16:20 keine Meldung", "Anna")),
            lines(
                words("Anna", "seit 16:20 keine Meldung", stale = true),
                words("P", "Zuhause"),
                words("S", "Zuhause"),
                words("L", "Zuhause"),
            ),
        )
        assertEquals(
            listOf(line("Arbeit"), line("unterwegs", "P", "L")),
            lines(words("P", "unterwegs"), words("A", "Arbeit"), words("L", "unterwegs"), words("B", "Arbeit"), words("C", "Arbeit")),
        )
    }

    @Test
    fun `equally frequent words take the order of the persons, stale ones always keep their name`() {
        assertEquals(
            listOf(line("Zuhause"), line("seit 16:20 keine Meldung", "Anna")),
            lines(words("Anna", "seit 16:20 keine Meldung", stale = true), words("Ben", "Zuhause")),
        )
        assertEquals(
            listOf(line("Arbeit"), line("unterwegs", "Ben")),
            lines(words("Anna", "Arbeit"), words("Ben", "unterwegs")),
        )
        assertEquals(
            listOf(line("seit 15:00 keine Meldung", "Anna"), line("seit 16:20 keine Meldung", "Ben")),
            lines(
                words("Anna", "seit 15:00 keine Meldung", stale = true),
                words("Ben", "seit 16:20 keine Meldung", stale = true),
            ),
        )
        assertEquals(
            listOf(line("seit 16:20 keine Meldung")),
            lines(
                words("Anna", "seit 16:20 keine Meldung", stale = true),
                words("Ben", "seit 16:20 keine Meldung", stale = true),
            ),
        )
        assertEquals(listOf(line("Zuhause")), lines(words("Anna", ""), words("Ben", "Zuhause")))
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

    private fun person(name: String, caption: String, stale: Boolean = false) = MapPerson(
        name, name, 0, if (stale) PersonState.STALE else PersonState.PLACE, 0.0, 0.0, null, null, name, caption,
    )

    @Test
    fun `the room below counts every line of words as high as it is when wrapped`() {
        val persons = listOf(
            person("P", "Zuhause"),
            person("Anna", "seit 16:20 keine Meldung", stale = true),
            person("S", "Zuhause"),
        )

        // The second line wraps: twice as high. 4 between the two.
        val room = roomFor(persons, 120f, 300f, height = 790f, credit = 38f, fontScale = 2f) { text, _ ->
            80f to if (text.startsWith("Anna")) 78f else 42f
        }

        assertTrue("$room", room.bottom - 300f >= 76f + 14f + 124f)
        // Room for the bubble of three above, and half of its width at the sides.
        assertTrue("$room", room.top - 120f >= 74f)
        assertEquals(bubbleSize(3).first / 2 + 4, room.side, 0.01f)
    }

    @Test
    fun `at the sides there is room for the widest words, alone or below a bubble`() {
        val persons = listOf(person("P", "Zuhause"), person("Anna", "seit 16:20 keine Meldung", stale = true))
        fun side(wide: String) = roomFor(persons, 120f, 300f, height = 790f, credit = 20f, fontScale = 1f) { text, most ->
            (if (text == wide) minOf(220f, most) else 60f) to 24f
        }.side

        assertEquals(114f, side("Anna: seit 16:20 keine Meldung"), 0.01f)
        // A single marker's words are no wider than its label.
        assertEquals(94f, side("seit 16:20 keine Meldung"), 0.01f)
    }

    @Test
    fun `a single person needs neither a bubble nor its words`() {
        val room = roomFor(listOf(person("P", "Zuhause")), 120f, 260f, height = 844f, credit = 20f, fontScale = 1f) { text, _ ->
            throw AssertionError("measured $text")
        }

        assertEquals(RoomForPersons(56f, 160f, 260f + 88f), room)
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

    @Test
    fun `above the persons there is room for the bubble they would share`() {
        // Four: a bubble of 104, its tip and dot another 14.
        val fit = fitPadding(height = 844f, top = 120f, bottom = 260f, credit = 20f, fontScale = 1f, persons = 4)

        assertTrue("$fit", fit.top - 120f >= 118f)
        assertTrue("$fit", fitPadding(844f, 120f, 260f, 20f, 1f, persons = 1).top - 120f == 40f)
    }

    @Test
    fun `on a low map the bubble stays clear of the head before the words below`() {
        val fit = fitPadding(height = 700f, top = 120f, bottom = 350f, credit = 38f, fontScale = 2f, persons = 4)

        assertTrue("$fit", fit.top - 120f >= 118f)
        assertTrue("$fit", fit.bottom >= 350f && 700f - fit.top - fit.bottom >= 47.9f)
    }
}
