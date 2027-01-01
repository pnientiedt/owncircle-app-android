package de.pnientiedt.owncircle.service

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

interface AreaWatch {
    fun watch(lat: Double, lon: Double, radius: Double)
    fun stop()
}

/** One geofence around where the device rests; leaving it wakes the tracking. */
@SuppressLint("MissingPermission") // Without the permission the request fails and motion detection remains.
class GeofenceSource(private val context: Context, private val onFailed: (Int?) -> Unit) : AreaWatch {
    private val client = LocationServices.getGeofencingClient(context)

    override fun watch(lat: Double, lon: Double, radius: Double) {
        val fence = Geofence.Builder()
            .setRequestId(ID)
            .setCircularRegion(lat, lon, radius.toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_EXIT)
            .addGeofence(fence)
            .build()
        runCatching { client.addGeofences(request, intent()).addOnFailureListener { onFailed(it.statusCode) } }
            .onFailure { onFailed(it.statusCode) }
    }

    override fun stop() {
        runCatching { client.removeGeofences(listOf(ID)) }
    }

    private fun intent() = EventReceiver.playServicesIntent(context, EventReceiver.ACTION_GEOFENCE)

    private companion object {
        const val ID = "resting"
    }
}
