package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors

/**
 * A day as a bar: stays wide in the colour of the place, ways narrow in the colour of the person,
 * times without data stay empty. The list row says in words where the person is.
 */
@Composable
fun DayBar(parts: List<DayPart>, person: Int, places: Map<String, Int>, modifier: Modifier = Modifier) {
    val colors = LocalOwnColors.current
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        val line = 2.dp.toPx()
        drawRect(colors.spur, Offset(0f, (size.height - line) / 2), Size(size.width, line))
        parts.forEach { part ->
            val trip = part.kind == "trip"
            val height = if (trip) 3.dp.toPx() else size.height
            val color = if (trip) {
                colors.person(person)
            } else {
                places[part.placeId]?.let(colors::place) ?: colors.halt
            }
            drawRoundRect(
                color,
                Offset(part.start * size.width, (size.height - height) / 2),
                Size(maxOf((part.end - part.start) * size.width, 1.dp.toPx()), height),
                CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}
