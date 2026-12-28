package de.pnientiedt.owncircle.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** What Red Hat takes by itself. */
private const val FONT_LINE = 1.333f

/**
 * For a heading with lines closer than the font's own: the first and last line get as high as the
 * others. [size] is the font size in sp, [line] the line height in em.
 */
fun Modifier.closeLines(size: Float, line: Float) = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    val above = ((FONT_LINE - line) * size).sp.toPx().roundToInt()
    layout(text.width, text.height - above) { text.place(0, -above / 2) }
}
