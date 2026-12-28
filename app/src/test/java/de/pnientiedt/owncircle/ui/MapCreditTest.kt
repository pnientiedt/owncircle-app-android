package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.ui.map.MapCredit
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MapCreditTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the credit leaves the button beside it free at large text`() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                OwnTheme { Box(Modifier.width(320.dp)) { MapCredit() } }
            }
        }

        val credit = compose.onNodeWithText("© OpenMapTiles, © OpenStreetMap, OpenFreeMap").getUnclippedBoundsInRoot()

        // The button: 52 wide, 16 from the edge.
        assertTrue("$credit", credit.right <= 320.dp - 68.dp)
    }
}
