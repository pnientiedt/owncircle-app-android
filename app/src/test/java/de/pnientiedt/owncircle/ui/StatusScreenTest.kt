package de.pnientiedt.owncircle.ui

import android.Manifest
import android.app.Application
import android.location.LocationManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.service.TrackingService
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.status.deviceState
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class StatusScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun model(): StatusViewModel {
        val graph = AppGraph.get(app)
        return StatusViewModel(
            StateStore(app), graph.deviceStore, graph.queue::count, { deviceState(app) },
            Registration(FakeBackend(), graph.deviceStore, "Phone"),
        )
    }

    /** The part of "Me" about sharing, on a page of its own. */
    @Composable
    private fun Status(model: StatusViewModel) {
        val status = rememberStatus(model)
        PageList(10.dp) { statusItems(model, status, name = "", color = 0, signIn = {}) }
    }

    private fun show() {
        val model = model()
        compose.setContent { Status(model) }
    }

    private fun grantLocation() = shadowOf(app).grantPermissions(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_BACKGROUND_LOCATION,
    )

    private fun fix(problem: StatusProblem) = compose.onNodeWithTag("fix-$problem").performScrollTo()

    @Test
    fun `missing permissions can be granted and keep sharing off`() {
        show()

        fix(StatusProblem.NO_PRECISE_LOCATION).assertIsEnabled()
        // Android only offers "all the time" after the location itself was granted.
        fix(StatusProblem.NO_BACKGROUND_LOCATION).assertIsNotEnabled()
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test
    fun `the switch starts sharing once the location is allowed all the time`() {
        grantLocation()
        show()

        compose.onNode(isToggleable()).assertIsEnabled().performClick()

        assertEquals(TrackingService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    }

    @Test
    fun `sharing is switched by the whole row`() {
        grantLocation()
        show()

        compose.onNode(isToggleable() and hasText("You are not sharing")).performClick()

        assertEquals(TrackingService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    }

    @Test
    fun `a switched off location leads to the location settings`() {
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(false)
        show()

        fix(StatusProblem.LOCATION_OFF).performClick()

        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, shadowOf(app).nextStartedActivity.action)
    }

    @Test
    fun `granting physical activity while sharing tells the service`() {
        grantLocation()
        StateStore(app).save(TrackingState(sharing = true))
        show()
        compose.waitForIdle()
        shadowOf(app).clearStartedServices()

        shadowOf(app).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()

        assertEquals(TrackingService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    }

    @Test
    fun `the button for waiting positions sends them`() {
        val graph = AppGraph.get(app)
        graph.queue.add(Effect.Report(Position(1.0, 2.0, 5f), emptySet(), true, 0))
        var sent = 0
        val model = StatusViewModel(
            StateStore(app), graph.deviceStore, graph.queue::count, { deviceState(app) },
            Registration(FakeBackend(), graph.deviceStore, "Phone"), send = { sent++ },
        )
        compose.setContent { Status(model) }

        compose.onNodeWithText("Send now").performScrollTo().performClick()

        assertEquals(1, sent)
    }
}
