package de.pnientiedt.owncircle.service

import android.content.Context
import androidx.core.content.edit
import de.pnientiedt.owncircle.tracking.TrackingState
import kotlinx.serialization.json.Json

/** Keeps the tracking state on the device, so that it survives the end of the process. */
class StateStore(context: Context) {
    private val preferences = context.getSharedPreferences("tracking", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): TrackingState = preferences.getString(KEY, null)
        ?.let { runCatching { json.decodeFromString<TrackingState>(it) }.getOrNull() }
        ?: TrackingState()

    fun save(state: TrackingState) = preferences.edit { putString(KEY, json.encodeToString(state)) }

    private companion object {
        const val KEY = "state"
    }
}
