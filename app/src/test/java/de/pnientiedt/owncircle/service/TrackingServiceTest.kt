package de.pnientiedt.owncircle.service

import android.Manifest
import android.app.Application
import android.content.Intent
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.tracking.Gps
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.TrackingState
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

    /** What the sensor was told, and how it tells of a movement. */
    val sensorWaits = mutableListOf<Boolean>()
    lateinit var move: () -> Unit
    lateinit var sensorFailed: (Int?) -> Unit
    var watched = 0
    lateinit var areaFailed: (Int?) -> Unit

    override fun createSensor(onMotion: () -> Unit, onFailed: (Int?) -> Unit): MotionSensor {
        move = onMotion
        sensorFailed = onFailed
        return object : MotionSensor {
            override fun set(on: Boolean) {
                sensorWaits += on
            }
        }
    }

    override fun createArea(onFailed: (Int?) -> Unit): AreaWatch {
        areaFailed = onFailed
        return object : AreaWatch {
            override fun watch(lat: Double, lon: Double, radius: Double) {
                watched++
            }

            override fun stop() = Unit
        }
    }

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

    /** As a new process finds it: sharing, resting at a made-up spot. */
    private fun resting() = StateStore(app).save(
        TrackingState(sharing = true, position = Position(10.0, 20.0, 10f), heartbeatAt = Long.MAX_VALUE),
    )

    @Test
    fun `a restarted service waits for the sensor again, and no more once sharing is off`() {
        resting()

        command { TrackingService.refresh(app) }
        assertEquals(listOf(true), controller.get().sensorWaits)
        command { TrackingService.stop(app) }

        assertEquals(false, controller.get().sensorWaits.last())
    }

    @Test
    fun `a movement told by the sensor starts a check and is logged as its own event`() {
        resting()
        command { TrackingService.refresh(app) }

        controller.get().move()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(Gps.CHECK, StateStore(app).load().gps)
        assertEquals(false, controller.get().sensorWaits.last())
        assertTrue(EventLog(app).entries().any { it.text.startsWith("SignificantMotion → GPS CHECK") })
    }

    @Test
    fun `the resting area is registered again when location is switched back on`() {
        resting()
        command { TrackingService.refresh(app) }
        val location = shadowOf(app.getSystemService(LocationManager::class.java))
        val before = controller.get().watched

        location.setLocationEnabled(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(before, controller.get().watched)
        location.setLocationEnabled(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(before + 1, controller.get().watched)
    }

    @Test
    fun `failed registrations show up in the log and the recording`() {
        val diagnosis = AppGraph.get(app).diagnosis
        diagnosis.start()
        resting()
        command { TrackingService.refresh(app) }

        controller.get().areaFailed(1004)
        controller.get().sensorFailed(null)

        val log = EventLog(app).entries().map { it.text }
        assertTrue(log.toString(), "geofence registration failed (1004)" in log)
        assertTrue(log.toString(), "sensor registration failed" in log)
        diagnosis.seal()
        val recorded = diagnosis.sealed().joinToString("") { it.readText() }
        assertTrue(recorded, "\"type\":\"geofenceFailed\"" in recorded && "\"reason\":\"1004\"" in recorded)
        assertTrue(recorded, "\"type\":\"sensorFailed\"" in recorded)
    }

    @Test
    fun `an error of the geofence is not swallowed`() {
        val error = Intent(app, EventReceiver::class.java)
            .setAction(EventReceiver.ACTION_GEOFENCE)
            .putExtra("gms_error_code", 1000)

        EventReceiver().onReceive(app, error)

        assertEquals(listOf("geofence registration failed (1000)"), EventLog(app).entries().map { it.text })
    }
}
