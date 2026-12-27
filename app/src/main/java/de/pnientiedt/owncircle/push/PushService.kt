package de.pnientiedt.owncircle.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import de.pnientiedt.owncircle.AppGraph
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** The only thing that runs in the background besides sharing. */
class PushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) = AppGraph.get(this).arrivals.receive(message.data)

    override fun onNewToken(token: String) {
        // On a thread of Firebase, which waits for this.
        runBlocking { withTimeoutOrNull(TOKEN_MILLIS) { AppGraph.get(this@PushService).push.sync() } }
    }

    private companion object {
        const val TOKEN_MILLIS = 15_000L
    }
}
