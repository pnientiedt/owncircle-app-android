package de.pnientiedt.owncircle.push

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.serialization.Serializable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/** What Firebase needs of this app; it comes from the server, nothing of it is built in. */
@Serializable
data class PushOptions(val projectId: String, val senderId: String, val apiKey: String, val appId: String)

/** Firebase Messaging as far as the app uses it. */
interface Messaging {
    fun start(options: PushOptions)

    /** The token the server sends to; [start] comes first. */
    suspend fun token(): String

    suspend fun deleteToken()
}

class FirebaseClient(private val context: Context) : Messaging {
    override fun start(options: PushOptions) {
        // Once per process; changed settings count from the next start.
        if (FirebaseApp.getApps(context).isNotEmpty()) return
        FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder()
                .setProjectId(options.projectId)
                .setGcmSenderId(options.senderId)
                .setApiKey(options.apiKey)
                .setApplicationId(options.appId)
                .build(),
        )
    }

    override suspend fun token(): String = FirebaseMessaging.getInstance().token.await()

    override suspend fun deleteToken() {
        FirebaseMessaging.getInstance().deleteToken().await()
    }

    private suspend fun <T> Task<T>.await(): T = suspendCoroutine { continuation ->
        addOnCompleteListener {
            val error = it.exception
            if (it.isSuccessful) {
                continuation.resume(it.result)
            } else {
                continuation.resumeWithException(error ?: IllegalStateException("cancelled"))
            }
        }
    }
}

/** At the start of the process, so that a message arriving then is received. */
fun startStoredFirebase(context: Context) {
    val options = PushStore(context).options ?: return
    // Without push the app works all the same.
    runCatching { FirebaseClient(context).start(options) }
}
