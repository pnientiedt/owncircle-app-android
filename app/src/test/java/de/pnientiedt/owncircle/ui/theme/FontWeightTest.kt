package de.pnientiedt.owncircle.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The weights come from one variable font per family: each has to be drawn bolder than the one before. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FontWeightTest {
    @get:Rule
    val compose = createComposeRule()

    private val weights = listOf(Display to listOf(600, 700, 800), Body to listOf(400, 500, 600, 700))

    private fun tag(family: FontFamily, weight: Int) = "${if (family == Display) "display" else "body"}$weight"

    @Test
    fun `every weight is drawn with more ink than the lighter one`() {
        compose.setContent {
            Column(Modifier.background(Color.White)) {
                weights.forEach { (family, steps) ->
                    steps.forEach {
                        Text(
                            "Neuer Ort bei Anna", Modifier.testTag(tag(family, it)), color = Color.Black,
                            fontFamily = family, fontWeight = FontWeight(it), fontSize = 24.sp,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        weights.forEach { (family, steps) ->
            val ink = steps.map { ink(tag(family, it)) }
            // A weight that is only claimed draws the same pixels, or the few more of a faked bold.
            assertTrue("$steps: $ink", ink.zipWithNext().all { (lighter, bolder) -> bolder > lighter * 1.05 })
        }
    }

    /** How much of the node is covered, in black pixels. */
    private fun ink(tag: String): Double {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val view = (node.root as ViewRootForTest).view
        val drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(drawn))
            val bounds = node.boundsInRoot
            return (bounds.left.toInt() until bounds.right.toInt()).sumOf { x ->
                (bounds.top.toInt() until bounds.bottom.toInt()).sumOf { y -> 1 - (drawn.getPixel(x, y) and 0xff) / 255.0 }
            }
        } finally {
            drawn.recycle()
        }
    }
}
