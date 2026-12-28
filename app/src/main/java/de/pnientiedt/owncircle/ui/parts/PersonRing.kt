package de.pnientiedt.owncircle.ui.parts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.domain.initial
import de.pnientiedt.owncircle.ui.theme.Display
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors

/**
 * A person as ring: the form says the state, not only the colour. [heading] shows the arrow while on
 * the way; [label] is what a screen reader says instead.
 */
@Composable
fun PersonRing(
    name: String,
    color: Int,
    state: PersonState,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    heading: Float? = null,
    /** What the ring lies on, seen between its parts. */
    ground: Color = LocalOwnColors.current.flaeche,
) {
    val colors = LocalOwnColors.current
    val person = colors.person(color)
    Box(
        modifier.size(size).clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            // The drawing is made on a grid of 64.
            val unit = this.size.width / 64f
            val centre = Offset(32 * unit, 32 * unit)
            val arcTopLeft = Offset(4 * unit, 4 * unit)
            val arcSize = Size(56 * unit, 56 * unit)
            val stroke = Stroke(4 * unit, cap = StrokeCap.Round)
            drawCircle(ground, 31 * unit, centre)
            when (state) {
                PersonState.PLACE -> {
                    drawCircle(person, 28 * unit, centre, style = stroke)
                    drawCircle(person, 21.5f * unit, centre)
                }
                PersonState.MOVING -> {
                    rotate(heading ?: 0f, centre) {
                        // Open at the top.
                        drawArc(person, -66f, 312f, false, arcTopLeft, arcSize, style = stroke)
                        if (heading != null) {
                            val arrow = Path().apply {
                                moveTo(32 * unit, 0f)
                                lineTo(39.5f * unit, 10 * unit)
                                lineTo(24.5f * unit, 10 * unit)
                                close()
                            }
                            drawPath(arrow, person)
                        }
                    }
                    drawCircle(person, 21.5f * unit, centre)
                }
                PersonState.STALE -> {
                    val dashes = PathEffect.dashPathEffect(floatArrayOf(4 * unit, 5 * unit))
                    drawCircle(colors.veraltet, 28 * unit, centre, style = Stroke(3 * unit, pathEffect = dashes))
                    drawCircle(colors.veraltet, 21.5f * unit, centre)
                }
                PersonState.OFF -> drawCircle(colors.veraltet, 21.5f * unit, centre, style = Stroke(2 * unit))
            }
        }
        val letter = with(LocalDensity.current) { (size * 23 / 64).toSp() }
        Text(
            initial(name),
            color = if (state == PersonState.OFF) colors.veraltet else colors.aufPerson,
            fontFamily = Display,
            fontWeight = FontWeight.ExtraBold,
            fontSize = letter,
            lineHeight = letter,
        )
    }
}

/**
 * The own ring on the card of one's person colour: white while sharing, only a thin circle while
 * not. The words beside it say which, so it is not read aloud.
 */
@Composable
fun SharingRing(name: String, ground: Color, sharing: Boolean, modifier: Modifier = Modifier, size: Dp = 72.dp) {
    val white = LocalOwnColors.current.aufPerson
    Box(modifier.size(size).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val unit = this.size.width / 64f
            drawCircle(ground, 31 * unit)
            if (sharing) {
                drawCircle(white, 28 * unit, style = Stroke(4 * unit))
                drawCircle(white, 21.5f * unit)
            } else {
                drawCircle(white, 21.5f * unit, style = Stroke(2 * unit))
            }
        }
        val letter = with(LocalDensity.current) { (size * 23 / 64).toSp() }
        Text(
            initial(name),
            color = if (sharing) ground else white,
            fontFamily = Display,
            fontWeight = FontWeight.ExtraBold,
            fontSize = letter,
            lineHeight = letter,
        )
    }
}
