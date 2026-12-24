package de.pnientiedt.owncircle.account

import android.content.Context
import androidx.core.content.edit
import de.pnientiedt.owncircle.tracking.WifiId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** An access point the backend still has to hear about. */
@Serializable
data class PendingBssid(val circleId: String, val placeId: String, val ssid: String, val bssid: String)

/** What this device knows about its registration. Never backed up (see the manifest). */
class DeviceStore(context: Context) {
    private val preferences = context.getSharedPreferences("device", Context.MODE_PRIVATE)

    val key: String? get() = preferences.getString("key", null)
    val keyId: String? get() = preferences.getString("keyId", null)

    var placesVersion: String?
        get() = preferences.getString("placesVersion", null)
        set(value) = preferences.edit { putString("placesVersion", value) }

    /** The backend has newer places than the ones loaded last. */
    var placesStale: Boolean
        get() = preferences.getBoolean("placesStale", false)
        set(value) = preferences.edit { putBoolean("placesStale", value) }

    /** Time of the newest report the backend has confirmed, 0 if there is none. */
    var lastConfirmed: Long
        get() = preferences.getLong("lastConfirmed", 0)
        set(value) = preferences.edit { putLong("lastConfirmed", value) }

    /** The backend refused the key; nothing is sent until there is a new one. */
    var blocked: Boolean
        get() = preferences.getBoolean("blocked", false)
        set(value) = preferences.edit { putBoolean("blocked", value) }

    fun saveKey(keyId: String, key: String) = synchronized(lock) {
        preferences.edit {
            putString("keyId", keyId)
            putString("key", key)
            remove("blocked")
            // The places may belong to another account or be outdated.
            remove("placesVersion")
        }
    }

    /** Blocks sending if [refused] still is the key; false if there is a newer one. */
    fun block(refused: String): Boolean = synchronized(lock) {
        if (key != refused) return false
        blocked = true
        true
    }

    // Added by the service and removed by the sender, on different threads.
    fun addBssid(circleId: String, placeId: String, wifi: WifiId) = synchronized(lock) {
        saveBssids(pendingBssids() + PendingBssid(circleId, placeId, wifi.ssid, wifi.bssid))
    }

    fun removeBssid(pending: PendingBssid) = synchronized(lock) { saveBssids(pendingBssids() - pending) }

    fun pendingBssids(): Set<PendingBssid> = preferences.getStringSet("bssids", emptySet()).orEmpty()
        .map { Json.decodeFromString<PendingBssid>(it) }
        .toSet()

    private fun saveBssids(bssids: Set<PendingBssid>) =
        preferences.edit { putStringSet("bssids", bssids.map { Json.encodeToString(it) }.toSet()) }

    fun clear() = preferences.edit { clear() }

    private companion object {
        val lock = Any()
    }
}
