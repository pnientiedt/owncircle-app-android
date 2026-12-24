package de.pnientiedt.owncircle.report

import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.api.ApiClient
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.api.ReportDto
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.WifiId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import java.io.IOException

sealed interface FlushResult {
    data object Done : FlushResult
    data class Retry(val afterMs: Long) : FlushResult
    /** The backend refused the device key. */
    data object Blocked : FlushResult
    data object NotRegistered : FlushResult
}

/**
 * Brings everything that waits to the backend: the newest report first, so that the current
 * position is right at once, then the backlog. A report is removed only once it is confirmed.
 */
class ReportSender(
    private val queue: ReportQueue,
    private val api: ApiClient,
    private val deviceStore: DeviceStore,
    private val clock: () -> Long,
    /** False if the places did not arrive; they are loaded again then. */
    private val onPlaces: suspend (List<Place>) -> Boolean,
) {
    private val running = Mutex()
    private var failures = 0

    /** Runs [block] once a running flush is through; nothing is sent until it returns. */
    suspend fun <T> held(block: suspend () -> T): T = running.withLock { block() }

    suspend fun flush(): FlushResult = running.withLock {
        val key = deviceStore.key ?: return FlushResult.NotRegistered
        if (deviceStore.blocked) return FlushResult.Blocked
        try {
            queue.newest()?.let { send(key, listOf(it)) }
            while (true) {
                val batch = queue.oldest(BATCH)
                if (batch.isEmpty()) break
                send(key, batch)
            }
            sendBssids(key)
            if (deviceStore.placesVersion == null || deviceStore.placesStale) loadPlaces(key)
            failures = 0
            FlushResult.Done
        } catch (e: ApiException) {
            when {
                e.status != 401 -> retry()
                deviceStore.block(key) -> FlushResult.Blocked
                // There is a new key by now: once more, with that one.
                else -> FlushResult.Retry(0)
            }
        } catch (e: IOException) {
            retry()
        } catch (e: SerializationException) {
            retry()
        }
    }

    /** A rejected report must not block the others: a rejected batch is sent one by one. */
    private suspend fun send(key: String, batch: List<ReportDto>) {
        try {
            val reply = api.positions(key, batch)
            queue.remove(batch.map { it.id })
            val newest = batch.maxOf { it.ts }.coerceAtMost(clock())
            if (newest > deviceStore.lastConfirmed) deviceStore.lastConfirmed = newest
            if (reply.placesVersion != deviceStore.placesVersion) deviceStore.placesStale = true
        } catch (e: ApiException) {
            if (e.status != 400) throw e
            if (batch.size == 1) queue.remove(listOf(batch.single().id)) else batch.forEach { send(key, listOf(it)) }
        }
    }

    private suspend fun sendBssids(key: String) {
        for (pending in deviceStore.pendingBssids()) {
            try {
                api.learnBssid(key, pending.circleId, pending.placeId, WifiId(pending.ssid, pending.bssid))
            } catch (e: ApiException) {
                // A refusal stays a refusal; everything else is tried again.
                if (e.status == 401 || e.status !in 400..499) throw e
            }
            deviceStore.removeBssid(pending)
        }
    }

    private suspend fun loadPlaces(key: String) {
        val loaded = api.devicePlaces(key)
        if (!onPlaces(loaded.places)) {
            deviceStore.placesStale = true
            return
        }
        deviceStore.placesVersion = loaded.placesVersion
        deviceStore.placesStale = false
    }

    private fun retry(): FlushResult {
        val wait = (FIRST_WAIT shl failures.coerceAtMost(10)).coerceAtMost(MAX_WAIT)
        failures++
        return FlushResult.Retry(wait)
    }

    private companion object {
        const val BATCH = 100
        const val FIRST_WAIT = 10_000L
        const val MAX_WAIT = 900_000L
    }
}
