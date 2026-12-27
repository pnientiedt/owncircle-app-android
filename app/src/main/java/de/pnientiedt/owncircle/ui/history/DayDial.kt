package de.pnientiedt.owncircle.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.arc
import de.pnientiedt.owncircle.domain.segmentAt
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.time.ZoneId
import kotlin.math.atan2

/**
 * The day as a 24 hour ring, midnight at the top: stays wide in the colour of the place, ways narrow
 * in that of the person, times without data empty. The list below says the same in words.
 */
@Composable
fun DayDial(
    segments: List<Segment>,
    zone: ZoneId,
    person: Int,
    places: Map<String, Int>,
    selected: Long?,
    label: String,
    select: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOwnColors.current
    val measurer = rememberTextMeasurer()
    val drawn = segments.filter { it.kind != "gap" }
    val arcs = drawn.map { arc(it.from, it.to, zone) }
    val pick by rememberUpdatedState<(Float) -> Unit> { degrees -> segmentAt(arcs, degrees)?.let { select(drawn[it].from) } }
    val hourStyle = OwnType.klein.copy(color = colors.leise)

    Canvas(
        modifier
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                detectTapGestures { at ->
                    val x = at.x - size.width / 2f
                    val y = at.y - size.height / 2f
                    pick(((Math.toDegrees(atan2(x.toDouble(), -y.toDouble())) + 360) % 360).toFloat())
                }
            },
    ) {
        // The drawing is made on a grid of 400.
        val unit = size.minDimension / 400f
        val radius = 170 * unit
        val corner = Offset(center.x - radius, center.y - radius)
        val box = Size(2 * radius, 2 * radius)
        drawCircle(colors.spur, radius, center, style = Stroke(16 * unit))
        drawn.forEachIndexed { index, segment ->
            val (start, end) = arcs[index]
            val chosen = segment.from == selected
            val width = if (segment.kind == "stay") {
                if (chosen) 26 else 16
            } else {
                if (chosen) 12 else 6
            }
            val color = if (segment.kind == "trip") {
                colors.person(person)
            } else {
                places[segment.placeId]?.let(colors::place) ?: colors.halt
            }
            drawArc(
                color, start - 90, maxOf(end - start, 0.6f), false, corner, box,
                alpha = if (selected == null || chosen) 1f else 0.45f, style = Stroke(width * unit),
            )
        }
        listOf("0" to Offset(200f, 9f), "6" to Offset(391f, 200f), "12" to Offset(200f, 391f), "18" to Offset(9f, 200f))
            .forEach { (hour, at) ->
                val text = measurer.measure(hour, hourStyle)
                drawText(text, topLeft = Offset(at.x * unit - text.size.width / 2f, at.y * unit - text.size.height / 2f))
            }
    }
}
