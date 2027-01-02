package de.pnientiedt.owncircle.ui.map

import androidx.compose.ui.test.performClick
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi")
class MarkersTest {
    @get:Rule
    val compose = createComposeRule()

    private fun person(name: String, state: PersonState = PersonState.PLACE, caption: String = "Home") =
        MapPerson(name, name, 0, state, 0.0, 0.0, null, null, "$name, $caption", caption)

    private fun show(persons: List<MapPerson>, points: List<Pair<Float, Float>>, fontScale: Float = 1f) {
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            OwnTheme {
                CompositionLocalProvider(LocalDensity provides density) {
                    Box(Modifier.fillMaxSize()) { PersonMarkers(persons, points) }
                }
            }
        }
    }

    private fun tag(name: String) = compose.onNodeWithTag(name, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun ring(name: String) = compose.onNodeWithContentDescription("$name,", substring = true).getUnclippedBoundsInRoot()

    private val DpRect.middle get() = (left + right) / 2

    private fun DpRect.overlaps(other: DpRect) =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    @Test
    fun `two at the same position share a bubble whose tip points there, the place named once`() {
        show(listOf(person("Alex"), person("Ben")), listOf(195f to 400f, 195f to 400f))

        val bubble = tag("bubble")
        assertEquals(104f, (bubble.right - bubble.left).value, 0.5f)
        assertEquals(195f, bubble.middle.value, 0.5f)
        // Body of 56 and a tip of 8 that ends just above the dot.
        assertEquals(64f, (bubble.bottom - bubble.top).value, 0.5f)
        assertEquals(394f, bubble.bottom.value, 0.5f)
        val dot = tag("dot")
        assertEquals(195f, dot.middle.value, 0.5f)
        assertEquals(400f, ((dot.top + dot.bottom) / 2).value, 0.5f)
        assertEquals(1, compose.onAllNodesWithText("Home").fetchSemanticsNodes().size)
        assertEquals(414f, compose.onNodeWithText("Home").getUnclippedBoundsInRoot().top.value, 3.5f)
        // Each one is read out on its own, and drawn smaller than alone.
        assertEquals(44f, (ring("Alex").right - ring("Alex").left).value, 0.5f)
        assertTrue(ring("Alex").right < ring("Ben").left)
    }

    @Test
    fun `apart they keep their own ring of 58 at their position, without bubble and dots`() {
        show(listOf(person("Alex"), person("Ben")), listOf(100f to 400f, 300f to 400f))

        compose.onNodeWithTag("bubble", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("dot", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(58f, (ring("Alex").right - ring("Alex").left).value, 0.5f)
        assertEquals(100f, ring("Alex").middle.value, 0.5f)
        assertEquals(371f, ring("Alex").top.value, 0.5f)
        assertEquals(2, compose.onAllNodesWithText("Home").fetchSemanticsNodes().size)
    }

    @Test
    fun `three close together have a dot each at the true position`() {
        val points = listOf(180f to 400f, 200f to 390f, 195f to 412f)
        show(listOf(person("Alex"), person("Ben"), person("Cem")), points)

        val dots = compose.onAllNodesWithTag("dot", useUnmergedTree = true)
        assertEquals(3, dots.fetchSemanticsNodes().size)
        points.forEachIndexed { index, (x, y) ->
            val dot = dots[index].getUnclippedBoundsInRoot()
            assertEquals(x, dot.middle.value, 0.5f)
            assertEquals(y, ((dot.top + dot.bottom) / 2).value, 0.5f)
        }
        // Above the highest dot, a little more than above one.
        assertEquals(380f, tag("bubble").bottom.value, 0.5f)
    }

    private fun four(fontScale: Float) {
        show(
            listOf(
                person("Phil"),
                person("Sam"),
                person("Anna", PersonState.STALE, "no report since 16:20"),
                person("Lea"),
            ),
            List(4) { 195f to 400f },
            fontScale,
        )
    }

    @Test
    fun `four at one place stand two by two, the stale one is named below without overlap`() {
        four(1f)

        assertEquals(ring("Phil").top, ring("Sam").top)
        assertEquals(ring("Anna").top, ring("Lea").top)
        assertEquals(ring("Phil").left, ring("Anna").left)
        assertTrue(ring("Anna").top > ring("Phil").bottom)
        val place = compose.onNodeWithText("Home").getUnclippedBoundsInRoot()
        val stale = compose.onNodeWithText("Anna: no report since 16:20").getUnclippedBoundsInRoot()
        assertTrue("$place above $stale", place.bottom <= stale.top)
        assertTrue(!tag("bubble").overlaps(place))
    }

    @Test
    fun `with large text bubble and words stay apart`() {
        four(2f)

        val place = compose.onNodeWithText("Home").getUnclippedBoundsInRoot()
        val stale = compose.onNodeWithText("Anna: no report since 16:20").getUnclippedBoundsInRoot()
        val bubble = tag("bubble")
        assertTrue(!bubble.overlaps(place) && !bubble.overlaps(stale) && !place.overlaps(stale))
        assertEquals(104f, (bubble.right - bubble.left).value, 0.5f)
        assertEquals(0.dp, (ring("Phil").left - bubble.left) - 6.dp)
    }

    @Test
    fun `touches on the bubble reach the map below, which can be moved from there`() {
        var touched = 0
        compose.setContent {
            OwnTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { touched++ } })
                    PersonMarkers(listOf(person("Alex"), person("Ben")), List(2) { 195f to 400f })
                }
            }
        }

        // Between the two rings.
        compose.onNodeWithTag("bubble", useUnmergedTree = true).performTouchInput { click(center) }

        assertEquals(1, touched)
    }
    @Test
    fun `in a shared bubble the tapped ring counts`() {
        val picked = mutableListOf<String>()
        compose.setContent {
            OwnTheme {
                Box(Modifier.fillMaxSize()) {
                    PersonMarkers(
                        listOf(person("Alex"), person("Ben")),
                        listOf(195f to 400f, 195f to 400f),
                        pick = { picked += it },
                    )
                }
            }
        }

        compose.onNodeWithContentDescription("Ben", substring = true, useUnmergedTree = false).performClick()

        assertEquals(1, picked.size)
        assertEquals(person("Ben").id, picked.single())
    }

}
