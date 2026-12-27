package de.pnientiedt.owncircle.diagnosis

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.api.ApiClient
import de.pnientiedt.owncircle.api.ApiException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream

enum class SendResult { SENT, NOTHING, OFFLINE, LIMIT, FAILED, NOT_REGISTERED }

/** Brings the recording to the server, packed and part by part; a part is removed once it is there. */
class DiagnosisUpload(
    private val diagnosis: Diagnosis,
    private val api: ApiClient,
    private val deviceStore: DeviceStore,
    private val onWifi: () -> Boolean,
    private val now: () -> Long,
    /** Keeps the device awake while it sends by itself. */
    private val awake: suspend (suspend () -> SendResult) -> SendResult = { it() },
) {
    private val running = Mutex()

    @Volatile
    private var lastAuto = 0L

    /** Right away and over any network. */
    suspend fun send(): SendResult = running.withLock {
        val key = deviceStore.key ?: return SendResult.NOT_REGISTERED
        // What an earlier try left goes first. Only then the part being written is closed, so that
        // tries that fail do not cut the recording into ever more parts.
        val earlier = deliver(key)
        if (earlier != SendResult.SENT && earlier != SendResult.NOTHING) return earlier
        diagnosis.seal()
        val rest = deliver(key)
        if (rest == SendResult.NOTHING) earlier else rest
    }

    /** Sends the closed parts; [SendResult.NOTHING] if there was none to take. */
    private suspend fun deliver(key: String): SendResult {
        var sent = false
        for (part in diagnosis.sealed()) {
            val content = diagnosis.read(part) ?: continue
            // Another account meanwhile: what waits now is not for this key.
            if (deviceStore.key != key) break
            // Nothing but a line cut off.
            if (content.isEmpty()) {
                diagnosis.delete(part)
                continue
            }
            try {
                api.diagnosis(key, pack(content))
                sent = true
            } catch (e: ApiException) {
                // What the server will never take must not block the rest.
                if (e.status != 400 && e.status != 413) {
                    return if (e.status == 429) SendResult.LIMIT else SendResult.FAILED
                }
            } catch (e: IOException) {
                return SendResult.OFFLINE
            }
            diagnosis.delete(part)
        }
        return if (sent) SendResult.SENT else SendResult.NOTHING
    }

    /** By itself: only in wifi, once an hour or when the network changed. Null if it was not due. */
    suspend fun auto(networkChanged: Boolean = false): SendResult? {
        if (!networkChanged && lastAuto != 0L && now() - lastAuto < INTERVAL) return null
        if (diagnosis.pendingBytes() == 0L || !onWifi()) return null
        lastAuto = now()
        return awake { send() }
    }

    private fun pack(content: ByteArray): ByteArray {
        val packed = ByteArrayOutputStream()
        GZIPOutputStream(packed).use { it.write(content) }
        return packed.toByteArray()
    }

    private companion object {
        const val INTERVAL = 60 * 60_000L
    }
}

/** A wifi without a data limit; the hotspot of a phone usually has one. */
internal fun unmeteredWifi(context: Context): Boolean {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}
