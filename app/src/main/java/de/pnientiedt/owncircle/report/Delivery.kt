package de.pnientiedt.owncircle.report

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs the sender whenever there is a reason to: a new report, the network is back, or the waiting
 * time after a failure is over.
 */
class Delivery(
    scope: CoroutineScope,
    private val flush: suspend () -> FlushResult,
    private val onBlocked: () -> Unit,
) {
    private val triggers = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            var wait: Long? = null
            while (true) {
                val pause = wait
                if (pause == null) triggers.receive() else withTimeoutOrNull(pause) { triggers.receive() }
                wait = try {
                    val result = flush()
                    if (result == FlushResult.Blocked) onBlocked()
                    (result as? FlushResult.Retry)?.afterMs
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A broken database, say. Nothing is lost by waiting; a new report tries at once.
                    FAILED_WAIT
                }
            }
        }
    }

    fun trigger() {
        triggers.trySend(Unit)
    }

    private companion object {
        const val FAILED_WAIT = 900_000L
    }
}
