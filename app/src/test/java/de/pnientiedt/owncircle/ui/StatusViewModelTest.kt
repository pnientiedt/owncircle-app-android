package de.pnientiedt.owncircle.ui

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.status.DeviceState
import de.pnientiedt.owncircle.status.ProblemFix
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.status.fixFor
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.TrackingState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatusViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakeAuth()
    private val backend = FakeBackend(auth)
    private val store = DeviceStore(app)
    private var device = DeviceState(true, true, true, true, true, true)
    private var queued = 0

    private var refreshed = 0

    private fun viewModel() = StatusViewModel(
        StateStore(app), store, { queued }, { device }, Registration(backend, store, "Phone"), { refreshed++ },
    )

    @Test
    fun `it shows the last confirmed report, the place and what waits`() {
        StateStore(app).save(TrackingState(sharing = true, places = listOf(Places.home()), placeIds = setOf("home")))
        store.lastConfirmed = 42_000
        queued = 3

        val status = viewModel().status

        assertEquals(Status(true, 42_000, listOf("Home"), 3, emptyList(), Places.home()), status)
    }

    @Test
    fun `every problem shows up`() {
        device = DeviceState(false, false, false, false, false, false)
        store.blocked = true

        assertEquals(StatusProblem.entries.toSet(), viewModel().status.problems.toSet())
    }

    @Test
    fun `every problem leads to the matching setting`() {
        assertEquals(
            mapOf(
                StatusProblem.NO_PRECISE_LOCATION to ProblemFix.Permission(
                    listOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"),
                ),
                StatusProblem.NO_BACKGROUND_LOCATION to
                    ProblemFix.Permission(listOf("android.permission.ACCESS_BACKGROUND_LOCATION")),
                StatusProblem.LOCATION_OFF to ProblemFix.Open(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                StatusProblem.NO_ACTIVITY_PERMISSION to
                    ProblemFix.Permission(listOf("android.permission.ACTIVITY_RECOGNITION")),
                StatusProblem.NO_NOTIFICATIONS to ProblemFix.Open(Settings.ACTION_APP_NOTIFICATION_SETTINGS),
                StatusProblem.BATTERY_RESTRICTED to
                    ProblemFix.Open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                StatusProblem.DEVICE_BLOCKED to ProblemFix.RegisterAgain,
            ),
            StatusProblem.entries.associateWith(::fixFor),
        )
    }

    @Test
    fun `a blocked device can register again`() = runBlocking {
        store.saveKey("old", "ocd_old")
        store.blocked = true
        val model = viewModel()

        model.registerAgain()

        assertEquals("ocd_d1", store.key)
        assertEquals(emptyList<StatusProblem>(), model.status.problems)
        assertEquals(1, refreshed)
    }

    @Test
    fun `an expired sign in changes neither status nor tracking`() = runBlocking {
        StateStore(app).save(TrackingState(sharing = true))
        store.saveKey("k", "ocd_k")
        store.lastConfirmed = 5
        val before = viewModel().status
        auth.expired = true

        val model = viewModel()
        model.refresh()

        assertEquals(before, model.status)
        assertEquals("ocd_k", store.key)
        assertEquals(true, StateStore(app).load().sharing)

        store.blocked = true
        model.registerAgain()
        assertEquals(R.string.error_sign_in_again, model.message)
        assertEquals("ocd_k", store.key)
    }
}
