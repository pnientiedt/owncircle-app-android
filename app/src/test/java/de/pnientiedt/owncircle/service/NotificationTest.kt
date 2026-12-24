package de.pnientiedt.owncircle.service

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.tracking.TrackingState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class NotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val controller by lazy { Robolectric.buildService(ServiceWithRecordedMotion::class.java).create() }

    @Before
    fun grantAll() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        shadowOf(app.getSystemService(android.os.PowerManager::class.java))
            .setIgnoringBatteryOptimizations(app.packageName, true)
    }

    private fun command(send: () -> Unit) {
        send()
        controller.get().onStartCommand(shadowOf(app).nextStartedService, 0, 1)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun texts() = shadowOf(notifications).allNotifications.map {
        "${it.extras.getCharSequence(Notification.EXTRA_TITLE)} ${it.extras.getCharSequence(Notification.EXTRA_TEXT)}"
    }.joinToString()

    @Test
    fun `problems are named in the notification and disappear again`() {
        command { TrackingService.start(app) }
        assertFalse(texts().contains(app.getString(R.string.problem_location_off)))

        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(false)
        command { TrackingService.refresh(app) }
        assertTrue(texts().contains(app.getString(R.string.problem_location_off)))

        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
        DeviceStore(app).blocked = true
        command { TrackingService.refresh(app) }
        assertFalse(texts().contains(app.getString(R.string.problem_location_off)))
        assertTrue(texts().contains(app.getString(R.string.problem_device_blocked)))
    }

    @Test
    fun `a service that may not run any more says so`() {
        StateStore(app).save(TrackingState(sharing = true))
        shadowOf(app).denyPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )

        controller.get().reportStopped()

        assertTrue(texts().contains(app.getString(R.string.notification_stopped)))
    }

    @Test
    fun `events are recorded for the diagnostics`() {
        command { TrackingService.start(app) }

        assertTrue(EventLog(app).entries().any { it.text.startsWith("SharingOn") })
    }
}
