package de.pnientiedt.owncircle

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import kotlin.math.roundToInt

/**
 * The colour that was drawn at a place of a node, given as shares of its width and height. Needs
 * native graphics. (`captureToImage` waits for a frame that does not come here.)
 */
fun SemanticsNodeInteraction.pixel(x: Float, y: Float): Color = drawn { at -> at(x, y) }

/** Whether some pixel inside the node has exactly this colour. */
fun SemanticsNodeInteraction.shows(color: Color): Boolean =
    drawn { at -> (1..99).any { x -> (1..99).any { y -> at(x / 100f, y / 100f) == color } } }

/**
 * Draws the screen once and lets [read] look at it. The bitmap takes megabytes of native memory,
 * which the garbage collector does not see: one for every look, never released, and the test
 * process takes the machine that runs it down with it.
 */
private fun <T> SemanticsNodeInteraction.drawn(read: ((Float, Float) -> Color) -> T): T {
    val node = fetchSemanticsNode()
    val view = (node.root as ViewRootForTest).view
    val drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    try {
        view.draw(Canvas(drawn))
        val bounds = node.boundsInRoot
        return read { x, y ->
            Color(drawn.getPixel((bounds.left + bounds.width * x).toInt(), (bounds.top + bounds.height * y).roundToInt()))
        }
    } finally {
        drawn.recycle()
    }
}
