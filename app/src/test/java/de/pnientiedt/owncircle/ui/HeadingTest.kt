package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The headings of the setup on a phone of 390 wide. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeadingTest {
    @get:Rule
    val compose = createComposeRule()

    private val titles = listOf(
        R.string.notice_title, R.string.permission_location, R.string.permission_background,
        R.string.permission_activity, R.string.permission_notifications, R.string.battery_title,
        R.string.share_location, R.string.own_circle, R.string.name_question,
    )

    /** Every place where a line ends inside a word that would fit on a line of its own. */
    private fun needlessBreaks(): List<String> {
        var shown by mutableStateOf(titles.first() to 1f)
        lateinit var measurer: TextMeasurer
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, shown.second)) {
                measurer = rememberTextMeasurer()
                OwnTheme {
                    Box(Modifier.width(342.dp)) { Heading(LocalResources.current.getString(shown.first), "") }
                }
            }
        }
        return listOf(1f, 2f).flatMap { scale ->
            titles.flatMap { title ->
                shown = title to scale
                compose.waitForIdle()
                val layouts = mutableListOf<TextLayoutResult>()
                compose.onNodeWithTag("heading").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                breaks(layouts.single(), measurer).map { "$it at $scale" }
            }
        }
    }

    private fun breaks(layout: TextLayoutResult, measurer: TextMeasurer): List<String> {
        val text = layout.layoutInput.text.text
        return (0 until layout.lineCount - 1).mapNotNull { line ->
            val end = layout.getLineEnd(line, visibleEnd = true)
            if (text[end - 1] == ' ' || text.getOrNull(end) == ' ') return@mapNotNull null
            val word = text.substring(text.lastIndexOf(' ', end - 1) + 1).substringBefore(' ')
            val width = measurer.measure(word, layout.layoutInput.style, softWrap = false, maxLines = 1).size.width
            if (width > layout.layoutInput.constraints.maxWidth) null else text.substring(0, end) + "-"
        }
    }

    @Test
    @Config(qualifiers = "en-w390dp-h844dp-xxhdpi")
    fun `english headings are divided only where a word does not fit`() =
        assertEquals(emptyList<String>(), needlessBreaks())

    @Test
    @Config(qualifiers = "de-w390dp-h844dp-xxhdpi")
    fun `a word too long for its line is divided at a syllable, not anywhere`() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                OwnTheme { Box(Modifier.width(342.dp)) { Heading("Benachrichtigungen", "") } }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()

        compose.onNodeWithTag("heading").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        assertEquals(Hyphens.Auto, layouts.single().layoutInput.style.hyphens)
    }

    @Test
    @Config(qualifiers = "de-w390dp-h844dp-xxhdpi")
    fun `german headings are divided only where a word does not fit`() =
        assertEquals(emptyList<String>(), needlessBreaks())
}
