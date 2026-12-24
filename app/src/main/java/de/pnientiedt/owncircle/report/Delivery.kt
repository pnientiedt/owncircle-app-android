package de.pnientiedt.owncircle.report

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
                val result = flush()
                if (result == FlushResult.Blocked) onBlocked()
                wait = (result as? FlushResult.Retry)?.afterMs
            }
        }
    }

    fun trigger() {
        triggers.trySend(Unit)
    }
}
