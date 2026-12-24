package de.pnientiedt.owncircle.service

import android.Manifest
import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.report.ReportQueue
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class StartReceiverTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun grantLocation() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
    }

    private fun startedAfter(action: String, sharing: Boolean): String? {
        StateStore(app).save(TrackingState(sharing = sharing))
        StartReceiver().onReceive(app, Intent(action))
        return shadowOf(app).nextStartedService?.component?.className
    }

    @Test
    fun `boot starts the service when sharing is on`() {
        assertEquals(TrackingService::class.java.name, startedAfter(Intent.ACTION_BOOT_COMPLETED, sharing = true))
    }

    @Test
    fun `app update starts the service when sharing is on`() {
        assertEquals(TrackingService::class.java.name, startedAfter(Intent.ACTION_MY_PACKAGE_REPLACED, sharing = true))
    }

    @Test
    fun `an app update keeps the registration, the places and the waiting positions`() {
        DeviceStore(app).saveKey("key-id", "key")
        val queue = ReportQueue(app, 100, { 50 })
        queue.add(Effect.Report(Position(10.0, 20.0, 5f), setOf("home"), true, 1_000))
        StateStore(app).save(TrackingState(sharing = true, places = listOf(Places.home())))

        StartReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertEquals("key", DeviceStore(app).key)
        assertEquals(1, queue.count())
        assertEquals(listOf(Places.home()), StateStore(app).load().places)
    }

    @Test
    fun `boot does nothing when sharing is off`() {
        assertNull(startedAfter(Intent.ACTION_BOOT_COMPLETED, sharing = false))
    }

    @Test
    fun `app update does nothing when sharing is off`() {
        assertNull(startedAfter(Intent.ACTION_MY_PACKAGE_REPLACED, sharing = false))
    }

    @Test
    fun `other broadcasts are ignored`() {
        assertNull(startedAfter(Intent.ACTION_POWER_CONNECTED, sharing = true))
    }

    @Test
    fun `boot does nothing without the background location permission`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

        assertNull(startedAfter(Intent.ACTION_BOOT_COMPLETED, sharing = true))
    }

    @Test
    fun `sharing can be switched off after the location permission was taken away`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        StateStore(app).save(TrackingState(sharing = true))

        TrackingService.stop(app)

        assertFalse(StateStore(app).load().sharing)
        assertNull(shadowOf(app).nextStartedService)
    }
}
