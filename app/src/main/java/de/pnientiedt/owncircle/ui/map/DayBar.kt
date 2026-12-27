package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors

/**
 * A day as a bar: stays wide in the colour of the place, ways narrow in the colour of the person,
 * times without data stay empty. The list row says in words where the person is. [large] is the bar
 * of the large map, where the chosen segment has a dark ground.
 */
@Composable
fun DayBar(
    parts: List<DayPart>,
    person: Int,
    places: Map<String, Int>,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    large: Boolean = false,
    selected: Long? = null,
) {
    val colors = LocalOwnColors.current
    Canvas(modifier.fillMaxWidth().height(height).testTag("dayStrip")) {
        val line = 1.6.dp.toPx()
        drawRect(colors.spur, Offset(0f, (size.height - line) / 2), Size(size.width, line))
        val stay = if (large) size.height * 10 / 16 else size.height
        val trip = if (large) size.height * 3 / 16 else size.height * 0.3f
        val apart = 1.dp.toPx()
        parts.forEach { part ->
            val width = maxOf((part.end - part.start) * size.width - apart, apart)
            if (large && part.from == selected) {
                drawRect(colors.text, Offset(part.start * size.width, 0f), Size(maxOf(width, 4.dp.toPx()), size.height))
            }
            val thickness = if (part.kind == "trip") trip else stay
            val color = if (part.kind == "trip") {
                colors.person(person)
            } else {
                places[part.placeId]?.let(colors::place) ?: colors.halt
            }
            drawRoundRect(
                color,
                Offset(part.start * size.width, (size.height - thickness) / 2),
                Size(width, thickness),
                CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}
