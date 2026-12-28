package de.pnientiedt.owncircle.ui.parts

import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.pixel
import de.pnientiedt.owncircle.ui.theme.DarkColors
import de.pnientiedt.owncircle.ui.theme.LightColors
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The building blocks the screens share. */
@RunWith(RobolectricTestRunner::class)
class PartsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(content: @Composable () -> Unit) = compose.setContent { OwnTheme(dark = false) { content() } }

    @Test
    fun `text on a white area is in the text colour, not grey`() {
        var light = Color.Unspecified
        var dark = Color.Unspecified
        compose.setContent {
            OwnTheme(dark = false) { light = contentColorFor(LightColors.flaeche) }
            OwnTheme(dark = true) { dark = contentColorFor(DarkColors.flaeche) }
        }

        assertEquals(LightColors.text, light)
        assertEquals(DarkColors.text, dark)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "xxhdpi")
    fun `a switch that is on is green`() {
        show { OwnSwitch(true, modifier = Modifier.testTag("switch")) }

        assertEquals(Color(0xFF0B7466), compose.onNodeWithTag("switch").pixel(0.2f, 0.5f))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "xxhdpi")
    fun `a floating round button has no border in the dark view`() {
        compose.setContent { OwnTheme(dark = true) { RoundButton(R.drawable.ic_back, "Back", floating = true) {} } }

        // Just inside the left edge, where a border would be.
        assertEquals(DarkColors.flaeche, compose.onNodeWithContentDescription("Back").pixel(0.01f, 0.5f))
    }

    @Test
    fun `a switch row toggles as a whole`() {
        var on by mutableStateOf(false)
        show { SwitchRow("Arrivals", null, on) { on = it } }

        compose.onNodeWithText("Arrivals").assertIsOff().performClick().assertIsOn()
    }

    @Test
    fun `the main menu marks where one is`() {
        var chosen by mutableStateOf(0)
        show {
            BottomMenu(
                listOf(MenuItem("Map", R.drawable.ic_map, R.drawable.ic_map), MenuItem("Me", R.drawable.ic_me, R.drawable.ic_me)),
                chosen,
            ) { chosen = it }
        }

        compose.onNodeWithText("Map").assertIsSelected().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Me").assertIsNotSelected().performClick().assertIsSelected()
        assertEquals(1, chosen)
    }

    @Test
    fun `a field has its label above and takes what is typed`() {
        show {
            var value by remember { mutableStateOf("") }
            Field("Name", value, { value = it }, androidx.compose.ui.Modifier)
        }

        compose.onNodeWithTag("field").performTextInput("Home")

        val label = compose.onNodeWithText("Name", useUnmergedTree = true).getUnclippedBoundsInRoot()
        // The label is the head of the field, what is typed stands below it.
        val field = compose.onNodeWithTag("field").getUnclippedBoundsInRoot()
        assertTrue("$label above the box of $field", field.top == label.top && field.bottom >= label.bottom + 48.dp)
    }

    @Test
    fun `the box of a field is as wide as the field, also with little in it`() {
        compose.setContent { OwnTheme { Field("Name", "", {}) } }

        val field = compose.onNodeWithTag("field").getUnclippedBoundsInRoot()
        val box = compose.onNodeWithTag("fieldBox", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(field.right - field.left, box.right - box.left)
    }

    @Test
    fun `what a field holds is semi-bold, as in the design`() {
        compose.setContent { OwnTheme { Field("Name", "Home", {}) } }

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("field").fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertEquals(FontWeight.SemiBold, layouts.single().layoutInput.style.fontWeight)
    }

    @Test
    fun `text actions, round and red buttons in a card can be tapped`() {
        val taps = mutableListOf<String>()
        show {
            Card {
                IconRow("Places", R.drawable.ic_map, LightColors.an, detail = "2 places") { taps += "row" }
                CardLine()
                TextAction("Invite", R.drawable.ic_plus) { taps += "invite" }
                RoundButton(R.drawable.ic_back, "Back") { taps += "back" }
                DangerButton("Leave circle") { taps += "leave" }
            }
        }

        compose.onNodeWithText("Places").assertHeightIsAtLeast(60.dp).performClick()
        compose.onNodeWithText("Invite").assertHeightIsAtLeast(44.dp).performClick()
        compose.onNodeWithContentDescription("Back").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Leave circle").assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(listOf("row", "invite", "back", "leave"), taps)
    }
}
