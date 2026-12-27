package de.pnientiedt.owncircle.service

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import de.pnientiedt.owncircle.tracking.Fix
import de.pnientiedt.owncircle.tracking.Gps
import de.pnientiedt.owncircle.tracking.TrackingConfig

internal fun Location.toFix() = Fix(
    latitude, longitude, accuracy, if (hasSpeed()) speed else null, time,
    provider = provider, mock = true.takeIf { isMock },
)

/** Positions from the fused location provider, as often as the current mode asks for. */
@SuppressLint("MissingPermission") // The service only runs with the location permission.
class LocationSource(context: Context, private val config: TrackingConfig, onFix: (Fix) -> Unit) {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach { onFix(it.toFix()) }
        }
    }

    fun set(mode: Gps) {
        val interval = when (mode) {
            Gps.OFF -> return stop()
            Gps.CHECK -> config.checkIntervalMillis
            Gps.FOOT -> config.footIntervalMillis
            Gps.VEHICLE -> config.vehicleIntervalMillis
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, interval)
            .setMinUpdateIntervalMillis(interval)
            .build()
        runCatching { client.requestLocationUpdates(request, callback, Looper.getMainLooper()) }
    }

    fun stop() {
        client.removeLocationUpdates(callback)
    }

    companion object {
        private const val MAX_AGE = 10_000L
        private const val MAX_WAIT = 30_000L

        /** One fresh position, or null if none can be had. */
        fun current(context: Context, onResult: (Fix?) -> Unit) {
            val request = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                // Not an old cached position: a place is made where one stands now.
                .setMaxUpdateAgeMillis(MAX_AGE)
                .setDurationMillis(MAX_WAIT)
                .build()
            runCatching {
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(request, null)
                    .addOnSuccessListener { onResult(it?.toFix()) }
                    .addOnFailureListener { onResult(null) }
            }.onFailure { onResult(null) }
        }
    }
}
