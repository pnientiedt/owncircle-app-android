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
import androidx.compose.ui.text.font.FontWeight
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.arc
import de.pnientiedt.owncircle.domain.segmentAt
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Half of the space between two arcs, in degrees. */
private const val APART = 0.75f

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
    val hourStyle = OwnType.menue.copy(color = colors.leise, fontWeight = FontWeight.SemiBold)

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
        drawCircle(colors.linie, radius, center, style = Stroke(2 * unit))
        // A stroke for each hour inside the ring, every sixth one heavier.
        repeat(24) { hour ->
            val angle = Math.toRadians(hour * 15.0)
            val x = sin(angle).toFloat()
            val y = -cos(angle).toFloat()
            drawLine(
                colors.rand,
                Offset(center.x + 155 * unit * x, center.y + 155 * unit * y),
                Offset(center.x + 159 * unit * x, center.y + 159 * unit * y),
                (if (hour % 6 == 0) 1.6f else 0.8f) * unit,
            )
        }
        drawn.forEachIndexed { index, segment ->
            val (start, end) = arcs[index]
            val chosen = segment.from == selected
            val width = if (segment.kind == "stay") {
                if (chosen) 24 else 16
            } else {
                if (chosen) 12 else 5
            }
            val color = if (segment.kind == "trip") {
                colors.person(person)
            } else {
                places[segment.placeId]?.let(colors::place) ?: colors.halt
            }
            // A little apart from the neighbours.
            drawArc(
                color, start - 90 + APART, maxOf(end - start - 2 * APART, 0.6f), false, corner, box,
                style = Stroke(width * unit),
            )
        }
        listOf("0" to Offset(200f, 8f), "6" to Offset(392f, 200f), "12" to Offset(200f, 392f), "18" to Offset(8f, 200f))
            .forEach { (hour, at) ->
                val text = measurer.measure(hour, hourStyle)
                drawText(text, topLeft = Offset(at.x * unit - text.size.width / 2f, at.y * unit - text.size.height / 2f))
            }
    }
}
