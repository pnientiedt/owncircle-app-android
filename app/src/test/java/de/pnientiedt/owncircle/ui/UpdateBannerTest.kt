package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class UpdateBannerTest {
    @get:Rule
    val compose = createComposeRule()

    private var taps = 0

    private fun show(busy: Boolean = false, progress: Int? = null, error: Int? = null) =
        compose.setContent { UpdateBanner("9.0.0", busy, progress, error) { taps++ } }

    @Test
    fun `the banner names the version and installs on a tap`() {
        show()

        compose.onNodeWithText("Update to 9.0.0 available").assertExists()
        compose.onNodeWithText("Install").performClick()
        assertEquals(1, taps)
    }

    @Test
    @Config(qualifiers = "de")
    fun `the banner speaks German`() {
        show()

        compose.onNodeWithText("Update auf 9.0.0 verfügbar").assertExists()
        compose.onNodeWithText("Installieren").assertExists()
    }

    @Test
    fun `while loading it shows the progress and takes no tap`() {
        show(busy = true, progress = 42)

        compose.onNodeWithText("Loading… 42 %").assertIsNotEnabled()
    }

    @Test
    fun `before the first byte it says it is loading`() {
        show(busy = true)

        compose.onNodeWithText("Loading…").assertIsNotEnabled()
    }

    @Test
    fun `a failure is explained and the button works again`() {
        show(error = de.pnientiedt.owncircle.R.string.error_update_download)

        compose.onNodeWithText("The download did not work. Check the connection and try again.").assertExists()
        compose.onNodeWithText("Install").assertIsEnabled()
        assertEquals(0, compose.onAllNodesWithText("Loading…").fetchSemanticsNodes().size)
    }
}
