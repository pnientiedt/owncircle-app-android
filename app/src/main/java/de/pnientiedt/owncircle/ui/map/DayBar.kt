package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors

/**
 * A day as a bar: stays wide in the colour of the place, ways narrow in the colour of the person,
 * times without data stay empty. The list row says in words where the person is.
 */
@Composable
fun DayBar(
    parts: List<DayPart>,
    person: Int,
    places: Map<String, Int>,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    /** The start of the chosen segment; the others step back. */
    selected: Long? = null,
) {
    val colors = LocalOwnColors.current
    Canvas(modifier.fillMaxWidth().height(height)) {
        val line = 2.dp.toPx()
        drawRect(colors.spur, Offset(0f, (size.height - line) / 2), Size(size.width, line))
        parts.forEach { part ->
            val trip = part.kind == "trip" && part.from != selected
            val thickness = if (trip) minOf(size.height / 2, 10.dp.toPx()).coerceAtLeast(3.dp.toPx()) else size.height
            val color = if (part.kind == "trip") {
                colors.person(person)
            } else {
                places[part.placeId]?.let(colors::place) ?: colors.halt
            }
            drawRoundRect(
                color,
                Offset(part.start * size.width, (size.height - thickness) / 2),
                Size(maxOf((part.end - part.start) * size.width, 1.dp.toPx()), thickness),
                CornerRadius(1.5.dp.toPx()),
                alpha = if (selected == null || part.from == selected) 1f else 0.45f,
            )
        }
    }
}
