package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import kotlin.math.roundToInt

/**
 * The persons over the map, each at its screen position in [points]. Who would cover another shares
 * a bubble with them, whose tip points to where they are.
 */
@Composable
internal fun PersonMarkers(
    persons: List<MapPerson>,
    points: List<Pair<Float, Float>>,
    pick: (String) -> Unit = {},
) {
    val density = LocalDensity.current.density
    val measure = measureWords()
    groups(points, RING, density) { group -> wordSizes(group.map { persons[it] }, measure) }.forEach { group ->
        val members = group.map { persons[it] }
        key(members.first().id) {
            if (group.size == 1) {
                Single(members.single(), points[group.single()], pick)
            } else {
                Shared(members, group.map { points[it] }, spot(group.map { points[it] }, density), pick)
            }
        }
    }
}

@Composable
private fun Single(person: MapPerson, point: Pair<Float, Float>, pick: (String) -> Unit) {
    Column(
        Modifier.placed(point.first, point.second - RING / 2 * LocalDensity.current.density),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally,
    ) {
        Ring(person, RING, pick)
        if (person.caption.isNotEmpty()) Label(person.caption)
    }
}

@Composable
private fun Ring(person: MapPerson, size: Float, pick: (String) -> Unit) = PersonRing(
    person.name,
    person.color,
    person.state,
    person.label,
    Modifier.clip(CircleShape).clickable(role = Role.Button) { pick(person.id) },
    size = size.dp,
    heading = person.heading,
)

@Composable
private fun Shared(persons: List<MapPerson>, points: List<Pair<Float, Float>>, at: Spot, pick: (String) -> Unit) {
    val colors = LocalOwnColors.current
    val density = LocalDensity.current.density
    // Dark there is no shadow, a line instead.
    val line = if (colors.dark) BorderStroke(1.dp, colors.linie) else null

    // The dots lie at the true positions, one for all if that is one place.
    if (at.same) {
        Dot(colors.text, at.x, (at.top + at.bottom) / 2)
    } else {
        persons.zip(points).forEach { (person, point) ->
            val color = if (person.state == PersonState.STALE) colors.veraltet else colors.person(person.color)
            Dot(color, point.first, point.second)
        }
    }

    val width = bubbleSize(persons.size).first
    // A plain box, not a Surface: that would keep touches from the map below.
    Box(
        Modifier
            .placed(at.x, at.top - (gapAbove(at.same) - TIP) * density, above = true)
            .testTag("bubble")
            .shadow(if (colors.dark) 0.dp else 4.dp, BubbleShape)
            .background(colors.flaeche, BubbleShape)
            .then(if (line != null) Modifier.border(line, BubbleShape) else Modifier),
    ) {
        Column(
            Modifier.width(width.dp).padding(top = BUBBLE_PADDING.dp, bottom = (BUBBLE_PADDING + TIP).dp),
            Arrangement.spacedBy(BUBBLE_SPACING.dp),
            Alignment.CenterHorizontally,
        ) {
            var next = 0
            bubbleRows(persons.size).forEach { count ->
                val row = persons.subList(next, next + count)
                next += count
                Row(horizontalArrangement = Arrangement.spacedBy(BUBBLE_SPACING.dp)) {
                    row.forEach { key(it.id) { Ring(it, BUBBLE_RING, pick) } }
                }
            }
        }
    }

    Column(
        Modifier.placed(at.x, at.bottom + DOT_GAP * density),
        Arrangement.spacedBy(WORD_SPACING.dp),
        Alignment.CenterHorizontally,
    ) {
        captionLines(persons.map { it.words() }).forEach {
            Label(it.shown, most = WORDS_MOST.dp, border = line)
        }
    }
}

@Composable
private fun Dot(color: Color, x: Float, y: Float) = Box(
    Modifier
        .centredAt(x, y)
        .testTag("dot")
        .size(14.dp)
        .background(LocalOwnColors.current.flaeche, CircleShape)
        .padding(2.5.dp)
        .background(color, CircleShape),
)

/** A rounded field with a tip below, in one outline so that shadow and line follow it. */
private val BubbleShape: Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val tip = with(density) { TIP.dp.toPx() }
        val radius = with(density) { (BUBBLE_PADDING + BUBBLE_RING / 2).dp.toPx() }
        val body = Path().apply {
            addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height - tip), CornerRadius(radius)))
        }
        val point = Path().apply {
            moveTo(size.width / 2 - tip, size.height - tip - 1)
            lineTo(size.width / 2 + tip, size.height - tip - 1)
            lineTo(size.width / 2, size.height)
            close()
        }
        return Outline.Generic(Path.combine(PathOperation.Union, body, point))
    }
}

/** Puts the middle of the top edge, or of the bottom edge with [above], on a point of the map. */
private fun Modifier.placed(x: Float, y: Float, above: Boolean = false) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Int.MAX_VALUE))
    layout(placeable.width, placeable.height) {
        val top = if (above) y - placeable.height else y
        placeable.place(IntOffset((x - placeable.width / 2f).roundToInt(), top.roundToInt()))
    }
}
