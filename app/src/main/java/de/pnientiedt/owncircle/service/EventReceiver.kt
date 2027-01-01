package de.pnientiedt.owncircle.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

/** Receives alarm, geofence and motion detection and passes them on to the service. */
class EventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TIMER -> TrackingService.deliver(context, ACTION_TIMER)
            ACTION_GEOFENCE -> {
                val event = GeofencingEvent.fromIntent(intent) ?: return
                if (event.hasError()) {
                    // Android has dropped the geofence then; it is set again at the next rest, or when location is switched on.
                    registrationFailed(context, "geofence", event.errorCode)
                } else if (event.geofenceTransition == Geofence.GEOFENCE_TRANSITION_EXIT) {
                    TrackingService.deliver(context, ACTION_GEOFENCE)
                }
            }
            ACTION_MOTION -> {
                val latest = ActivityTransitionResult.extractResult(intent)?.transitionEvents?.lastOrNull() ?: return
                TrackingService.deliver(context, ACTION_MOTION, vehicle = latest.activityType in MotionSource.VEHICLES)
            }
        }
    }

    companion object {
        const val ACTION_TIMER = "de.pnientiedt.owncircle.TIMER"
        const val ACTION_GEOFENCE = "de.pnientiedt.owncircle.GEOFENCE"
        const val ACTION_MOTION = "de.pnientiedt.owncircle.MOTION"

        /** Play services add their result to the intent, so it has to be mutable. */
        fun playServicesIntent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, EventReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }
}
