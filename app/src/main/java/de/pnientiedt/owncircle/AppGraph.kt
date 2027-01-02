package de.pnientiedt.owncircle

import de.pnientiedt.owncircle.live.StreamConnector
import de.pnientiedt.owncircle.live.PreferencesLiveCache
import de.pnientiedt.owncircle.live.PahoConnector
import de.pnientiedt.owncircle.live.LiveCircle
import de.pnientiedt.owncircle.live.BackendLiveSource
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import de.pnientiedt.owncircle.ui.LocalePreselect
import de.pnientiedt.owncircle.ui.Language
import de.pnientiedt.owncircle.account.PasswordAuth
import de.pnientiedt.owncircle.account.CognitoClient
import de.pnientiedt.owncircle.account.AccountAuth
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.PowerManager
import androidx.annotation.VisibleForTesting
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.account.Session
import de.pnientiedt.owncircle.api.ApiClient
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.SignedInBackend
import de.pnientiedt.owncircle.diagnosis.Diagnosis
import de.pnientiedt.owncircle.diagnosis.DiagnosisUpload
import de.pnientiedt.owncircle.diagnosis.unmeteredWifi
import de.pnientiedt.owncircle.report.Delivery
import de.pnientiedt.owncircle.report.FlushResult
import de.pnientiedt.owncircle.report.ReportQueue
import de.pnientiedt.owncircle.report.ReportSender
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.service.TrackingService
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.TrackingState
import de.pnientiedt.owncircle.update.Updater
import de.pnientiedt.owncircle.update.Updates
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import de.pnientiedt.owncircle.push.ArrivalNotifier
import de.pnientiedt.owncircle.push.FirebaseClient
import de.pnientiedt.owncircle.push.Messaging
import de.pnientiedt.owncircle.push.PushTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.WeakHashMap
import java.util.concurrent.TimeUnit

/** The one queue, sender and connection of the process, shared by the service and the screens. */
class AppGraph private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // One client for everything, so that a connection is used again.
    val api = ApiClient(
        BuildConfig.SERVER_URL,
        OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build(),
    )
    val deviceStore = DeviceStore(context)
    val diagnosis = Diagnosis(context, System::currentTimeMillis, ::battery)
    val queue = ReportQueue(context, TrackingConfig().queueLimit, ::battery)
    val sender = ReportSender(queue, api, deviceStore, System::currentTimeMillis) {
        withContext(Dispatchers.Main) { applyPlaces(it) }
    }
    private val delivery = Delivery(scope, ::flushAwake) { TrackingService.refresh(context) }
    val diagnosisUpload = DiagnosisUpload(
        diagnosis, api, deviceStore, { unmeteredWifi(context) }, System::currentTimeMillis,
        { send -> awake("owncircle:diagnosis") { send() } },
    )
    private var watchingNetwork = false
    val prefs = AppPrefs(context)
    val language = Language(context)
    private val cognito = CognitoClient(api::config, OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build(), { language.current })
    val session: Session = Session(
        context, api, { deviceStore.keyId }, cognito::refresh, { language.current }, // What the screens kept goes with an expired sign in.
        onSignIn = { valid -> if (valid) liveCache.trust() else liveCache.distrust() },
        handOver = ::handOver,
    )
    var passwordAuth: PasswordAuth = AccountAuth(cognito, session)
        @VisibleForTesting set
    var connector: StreamConnector = PahoConnector()
        @VisibleForTesting set
    val liveCache = PreferencesLiveCache(context)

    /** The live view of a circle; it connects only between its start and stop. */
    fun liveCircle() = LiveCircle(BackendLiveSource(backend), connector, main, System::currentTimeMillis, liveCache.session())
    var backend: Backend = SignedInBackend(api, session)
        @VisibleForTesting set
    val registration: Registration = Registration(backend, deviceStore, android.os.Build.MODEL.orEmpty()) {
        send()
        syncPush()
    }

    var messaging: Messaging = FirebaseClient(context)
        @VisibleForTesting set(value) {
            field = value
            push = pushTokens()
        }
    var push: PushTokens = pushTokens()
        private set
    val arrivals = ArrivalNotifier(context, language, { push.accepts(it) }, System::currentTimeMillis)

    private fun pushTokens() = PushTokens(
        context, api::config, api::pushToken, deviceStore, { session.signedIn }, messaging, System::currentTimeMillis,
    )

    /** For what must go on when a screen is left or drawn anew, a download for example. */
    val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var updates = Updates(
        context, Updater(Updater.client()), BuildConfig.VERSION_CODE, BuildConfig.UPDATES, System::currentTimeMillis,
    )
        @VisibleForTesting set

    init {
        queue.onAdded = delivery::trigger
        diagnosis.onRecorded = ::sendDiagnosis
    }

    /** Sends the diagnosis recording if it is due; see [DiagnosisUpload.auto]. */
    fun sendDiagnosis() = sendDiagnosis(networkChanged = false)

    fun sendDiagnosis(networkChanged: Boolean) {
        scope.launch { diagnosisUpload.auto(networkChanged) }
    }

    /** Tells the server the push token if it does not have it yet. */
    fun syncPush() {
        main.launch { push.sync() }
    }

    /** Sends what waits; also from now on whenever the network comes back. */
    @Synchronized
    fun send() {
        if (!watchingNetwork) {
            watchingNetwork = true
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            runCatching {
                connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        delivery.trigger()
                        sendDiagnosis(networkChanged = true)
                    }
                })
            }
        }
        delivery.trigger()
        sendDiagnosis()
    }

    /** Preselects the language by the country, once and before the first sign in; waits at most 3 s. */
    suspend fun preselectLanguage() = LocalePreselect(context, language, { session.signedIn }) {
        val answer = scope.async {
            runCatching {
                val web = api.config().webUrl
                web.takeIf { it.isNotBlank() }?.let { ApiClient(it, short).locale().language }
            }.getOrNull()
        }
        withTimeoutOrNull(LOCALE_MILLIS) { answer.await() }
    }.run()

    private val short by lazy { OkHttpClient.Builder().callTimeout(LOCALE_MILLIS, TimeUnit.MILLISECONDS).build() }

    /** Forgets the account and everything recorded on this device. */
    /** How often the phone has been emptied; what a screen still holds then is of nobody. */
    var wipes by mutableIntStateOf(0)
        private set

    fun wipe() {
        session.signOut()
        forgetPerson()
        wipes++
        syncPush()
    }

    /** Somebody else is signing in. Call on the main thread. */
    private suspend fun handOver(signIn: () -> Unit) = registration.held {
        // At once, so that nothing new is recorded while a running flush finishes.
        stopSharing()
        sender.held {
            forgetPerson()
            signIn()
        }
        syncPush()
    }

    /**
     * Ends sharing without a last report: the state is emptied first, so that the service has
     * nothing left to report when it hears of it.
     */
    private fun stopSharing() {
        val store = StateStore(context)
        val wasSharing = store.load().sharing
        store.save(TrackingState())
        if (wasSharing) TrackingService.stop(context)
    }

    private fun forgetPerson() {
        push.forget()
        ArrivalNotifier.clear(context)
        deviceStore.clear()
        queue.clear()
        prefs.clear()
        liveCache.clear()
        EventLog(context).clear()
        diagnosis.clear()
        StateStore(context).save(TrackingState())
    }

    /** Loads the places again after the circle or a place was changed here. */
    fun reloadPlaces() {
        deviceStore.placesStale = true
        send()
    }

    /** Hands places from the backend to the tracking. Call on the main thread, like all state changes. */
    fun applyPlaces(places: List<Place>): Boolean {
        val store = StateStore(context)
        val state = store.load()
        // With sharing off nobody has to act on them, and no service is started for it.
        if (state.sharing) return TrackingService.setPlaces(context, places)
        store.save(state.copy(places = places))
        return true
    }

    private suspend fun flushAwake(): FlushResult = awake("owncircle:send") { sender.flush() }

    private suspend fun <T> awake(name: String, block: suspend () -> T): T {
        val lock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, name)
        lock.acquire(SEND_MILLIS)
        return try {
            block()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private fun battery(): Int = context.getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    companion object {
        private const val SEND_MILLIS = 60_000L
        private const val LOCALE_MILLIS = 3_000L

        // Per application object: there is one per process, and one per test.
        private val graphs = WeakHashMap<Context, AppGraph>()

        @Synchronized
        fun get(context: Context): AppGraph {
            val app = context.applicationContext
            return graphs.getOrPut(app) { AppGraph(app) }
        }
    }
}
