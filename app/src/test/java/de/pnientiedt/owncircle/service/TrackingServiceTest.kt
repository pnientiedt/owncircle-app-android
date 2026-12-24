package de.pnientiedt.owncircle.service

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Records whether each registration for motion detection could have worked. */
class ServiceWithRecordedMotion : TrackingService() {
    val registrations = mutableListOf<Boolean>()
    var stopped = false

    override fun createMotion() = object : MotionDetection {
        override fun start() {
            registrations += checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == 0
        }

        override fun stop() {
            stopped = true
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class TrackingServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val controller by lazy { Robolectric.buildService(ServiceWithRecordedMotion::class.java).create() }
    private var startId = 0

    @Before
    fun grantLocation() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
    }

    /** Sends what the app would send, as Android would deliver it. */
    private fun command(send: () -> Unit) {
        send()
        val intent: Intent = shadowOf(app).nextStartedService
        controller.get().onStartCommand(intent, 0, ++startId)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `motion detection is registered again when the permission comes after sharing`() {
        command { TrackingService.start(app) }
        shadowOf(app).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        command { TrackingService.start(app) }

        assertEquals(listOf(false, true), controller.get().registrations)
    }

    @Test
    fun `switching sharing off ends the sources and the service`() {
        command { TrackingService.start(app) }

        command { TrackingService.stop(app) }

        assertTrue(controller.get().stopped)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
    }
}
