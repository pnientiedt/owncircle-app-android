package de.pnientiedt.owncircle.service

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity

interface MotionDetection {
    /** May be called again, for instance once the permission was granted. */
    fun start()
    fun stop()
}

/** Tells when the device starts to walk, run, cycle or drive. */
@SuppressLint("MissingPermission") // Without the permission the request fails and the geofence remains.
class MotionSource(private val context: Context, private val onFailed: (Int?) -> Unit) : MotionDetection {
    private val client = ActivityRecognition.getClient(context)

    override fun start() {
        val transitions = (VEHICLES + ON_FOOT).map {
            ActivityTransition.Builder()
                .setActivityType(it)
                .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                .build()
        }
        runCatching {
            client.requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), intent())
                .addOnFailureListener { onFailed(it.statusCode) }
        }.onFailure { onFailed(it.statusCode) }
    }

    override fun stop() {
        runCatching { client.removeActivityTransitionUpdates(intent()) }
    }

    private fun intent() = EventReceiver.playServicesIntent(context, EventReceiver.ACTION_MOTION)

    companion object {
        val VEHICLES = listOf(DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE)
        private val ON_FOOT = listOf(DetectedActivity.WALKING, DetectedActivity.RUNNING)
    }
}
