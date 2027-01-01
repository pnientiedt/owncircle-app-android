package de.pnientiedt.owncircle.service

import android.content.Context
import com.google.android.gms.common.api.ApiException
import de.pnientiedt.owncircle.AppGraph

/** Notes that [what] (geofence, motion, sensor) could not be registered: on the phone and in a recording. */
fun registrationFailed(context: Context, what: String, code: Int?) {
    val suffix = code?.let { " ($it)" }.orEmpty()
    EventLog(context).add(System.currentTimeMillis(), "$what registration failed$suffix")
    AppGraph.get(context).diagnosis.registrationFailed(what, code)
}

/** The status code of Play services, if the failure has one. */
internal val Throwable.statusCode get() = (this as? ApiException)?.statusCode
