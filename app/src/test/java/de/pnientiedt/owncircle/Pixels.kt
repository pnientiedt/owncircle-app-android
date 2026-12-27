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
fun SemanticsNodeInteraction.pixel(x: Float, y: Float): Color {
    val node = fetchSemanticsNode()
    val view = (node.root as ViewRootForTest).view
    val drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(drawn))
    val bounds = node.boundsInRoot
    return Color(drawn.getPixel((bounds.left + bounds.width * x).toInt(), (bounds.top + bounds.height * y).roundToInt()))
}
