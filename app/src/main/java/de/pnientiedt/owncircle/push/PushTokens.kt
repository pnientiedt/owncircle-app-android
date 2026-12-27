package de.pnientiedt.owncircle.push

import android.content.Context
import androidx.core.content.edit
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.api.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** What is known about push on this phone. Never backed up. */
class PushStore(context: Context) {
    private val preferences = context.getSharedPreferences("push", Context.MODE_PRIVATE)

    var options: PushOptions?
        get() = preferences.getString("options", null)
            ?.let { runCatching { Json.decodeFromString<PushOptions>(it) }.getOrNull() }
        set(value) = preferences.edit {
            if (value == null) remove("options") else putString("options", Json.encodeToString(value))
        }

    /** The device key id and the token the server has been told, null if none. */
    var told: Pair<String, String>?
        get() {
            val keyId = preferences.getString("keyId", null) ?: return null
            return keyId to preferences.getString("token", null).orEmpty()
        }
        set(value) = preferences.edit {
            if (value == null) {
                remove("keyId")
                remove("token")
            } else {
                putString("keyId", value.first)
                putString("token", value.second)
            }
        }

    /** The token of the person before is still to be deleted. */
    var deletionPending: Boolean
        get() = preferences.getBoolean("deletionPending", false)
        set(value) = preferences.edit { putBoolean("deletionPending", value) }

    /** The server has no Firebase any more; [options] are only kept to delete the token. */
    var dropped: Boolean
        get() = preferences.getBoolean("dropped", false)
        set(value) = preferences.edit { putBoolean("dropped", value) }

    /** When the person before was forgotten; what happened earlier is not shown. */
    var since: Long
        get() = preferences.getLong("since", 0)
        set(value) = preferences.edit { putLong("since", value) }
}

private val running = Mutex()

/** Tells the server where to send notifications for this phone, and takes it back. */
class PushTokens(
    private val context: Context,
    private val config: suspend () -> Config,
    /** With the device key. */
    private val send: suspend (key: String, token: String) -> Unit,
    private val device: DeviceStore,
    private val signedIn: () -> Boolean,
    private val messaging: Messaging,
    private val now: () -> Long,
) {
    private val store = PushStore(context)

    /** The settings of the server have been asked for in this process. */
    private var asked = false

    /**
     * Called after a registration, when the app is opened and when Firebase has a new token. What
     * fails is tried at the next call.
     */
    suspend fun sync() = running.withLock {
        try {
            if (store.deletionPending) delete()
            if (!signedIn() || device.blocked) return@withLock
            val key = device.key ?: return@withLock
            val keyId = device.keyId ?: return@withLock
            val options = options() ?: return@withLock
            messaging.start(options)
            val token = messaging.token()
            if (store.told == keyId to token) return@withLock
            send(key, token)
            store.told = keyId to token
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Push is what the app can do without.
        }
    }

    private suspend fun options(): PushOptions? {
        if (!asked) {
            val answer = try {
                config()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return store.options.takeUnless { store.dropped }
            }
            asked = true
            val options = answer.firebase?.let { firebase ->
                firebase.appIds[context.packageName]
                    ?.let { PushOptions(firebase.projectId, firebase.senderId, firebase.apiKey, it) }
            }
            if (options != null) {
                store.options = options
                store.dropped = false
            } else if (store.options != null) {
                // The token on this phone has to go, and deleting it takes the settings.
                store.dropped = true
                store.told = null
                store.deletionPending = true
                delete()
            }
        }
        return store.options.takeUnless { store.dropped }
    }

    private suspend fun delete() {
        val options = store.options
        if (options != null) {
            messaging.start(options)
            messaging.deleteToken()
        }
        store.deletionPending = false
        if (store.dropped) {
            store.options = null
            store.dropped = false
        }
    }

    /** Signed out or somebody else: at once nothing is shown; [sync] deletes the token. */
    fun forget() {
        // Without a token told there may still be one on the phone.
        store.deletionPending = store.options != null
        store.told = null
        store.since = now()
    }

    /** Whether a notification of something that happened at [at] is for the person on this phone. */
    fun accepts(at: Long): Boolean =
        signedIn() && !device.blocked && !store.deletionPending && at > store.since &&
            device.keyId != null && store.told?.first == device.keyId
}
