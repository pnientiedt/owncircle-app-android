package de.pnientiedt.owncircle.ui

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.service.TrackingService
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class StartScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `missing permissions can be granted and keep sharing off`() {
        compose.setContent { StartScreen() }

        assertEquals(4, compose.onAllNodesWithText("Allow").fetchSemanticsNodes().size)
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test
    fun `the switch starts sharing once the location is allowed all the time`() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
        compose.setContent { StartScreen() }

        compose.onNode(isToggleable()).assertIsEnabled().performClick()

        assertEquals(TrackingService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    }

    @Test
    fun `the debug build offers the wifi place and shows events to the second`() {
        EventLog(app).add(1_000_000, "WifiLost")
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(1_000_000))
        compose.setContent { StartScreen() }

        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Add connected Wi-Fi as a known place"))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("$time  WifiLost"))
    }
}
