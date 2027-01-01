package de.pnientiedt.owncircle.service

import android.content.res.Configuration
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.IBinder
import android.os.PowerManager
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.status.deviceState
import de.pnientiedt.owncircle.status.problems
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.TrackingEngine
import de.pnientiedt.owncircle.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Foreground service that feeds the engine with what Android reports and carries out its orders.
 * All events pass one after the other through a single coroutine.
 */
open class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val events = Channel<Command>(Channel.UNLIMITED)
    private val config = TrackingConfig()

    private lateinit var store: StateStore
    private lateinit var runtime: TrackingRuntime
    private lateinit var wifi: WifiMonitor
    private lateinit var location: LocationSource
    private lateinit var motion: MotionDetection
    private lateinit var geofence: AreaWatch
    private lateinit var sensor: MotionSensor
    private lateinit var alarm: AlarmScheduler
    private var timer: Job? = null
    private var watching = false

    /** An event and the start of the service that brought it, 0 for the own sources. */
    private data class Command(val event: Event, val startId: Int)

    /** Location switched off or on while sharing: the notification has to say so. */
    private val locationMode = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateNotification()
            if (getSystemService(LocationManager::class.java).isLocationEnabled) runtime.watchAreaAgain()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Another language was chosen: the notification follows. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (watching) updateNotification()
    }

    /** Texts in the chosen language, also before Android 13. */
    private fun text(id: Int): String = AppGraph.get(this).language.wrap(this).getString(id)

    override fun onCreate() {
        super.onCreate()
        store = StateStore(this)
        runtime = TrackingRuntime(
            store, TrackingEngine(config), AppGraph.get(this).queue, ::execute, AppGraph.get(this).diagnosis::observe,
        )
        wifi = WifiMonitor(this) { id ->
            val now = System.currentTimeMillis()
            send(if (id == null) Event.WifiLost(now) else Event.WifiConnected(id, now))
        }
        location = LocationSource(this, config) { send(Event.NewFix(it)) }
        motion = createMotion()
        geofence = createArea { registrationFailed(this, "geofence", it) }
        sensor = createSensor(::moved) { registrationFailed(this, "sensor", it) }
        alarm = AlarmScheduler(this)
        scope.launch {
            for (command in events) handle(command)
        }
    }

    protected open fun createArea(onFailed: (Int?) -> Unit): AreaWatch = GeofenceSource(this, onFailed)

    protected open fun createSensor(onMotion: () -> Unit, onFailed: (Int?) -> Unit): MotionSensor =
        SignificantMotionSensor(significantMotionTrigger(this), onMotion) { onFailed(null) }

    protected open fun createMotion(): MotionDetection =
        MotionSource(this) { registrationFailed(this, "motion", it) }

    private fun moved() {
        stayAwake()
        send(Event.SignificantMotion(System.currentTimeMillis()))
    }

    /** Keeps the device awake until the coroutine has seen the event. */
    private fun stayAwake() = getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "owncircle:event")
        .acquire(WAKE_MILLIS)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!goForeground()) {
            if (store.load().sharing) reportStopped()
            stopSelf()
            return START_NOT_STICKY
        }
        stayAwake()

        val now = System.currentTimeMillis()
        // A new process: set up sources, alarm and geofence again.
        if (!watching && store.load().sharing) {
            runtime.resume()
            watch()
        }
        // Registering fails silently without the permission, which may have been granted since.
        if (intent?.action == ACTION_START && watching) motion.start()
        val event = intent?.let { event(it, now) }
        if (event != null) {
            send(event, startId)
        } else if (!store.load().sharing) {
            stopSelf(startId)
        }
        return START_STICKY
    }

    private fun event(intent: Intent, now: Long): Event? = when (intent.action) {
        ACTION_START -> Event.SharingOn(now)
        ACTION_STOP -> Event.SharingOff(now)
        ACTION_REFRESH -> null
        ACTION_PLACES -> intent.getStringExtra(EXTRA_PLACES)
            ?.let { Event.PlacesChanged(Json.decodeFromString<List<Place>>(it), now) }
        EventReceiver.ACTION_TIMER -> Event.TimerFired(now)
        EventReceiver.ACTION_GEOFENCE -> Event.LeftGeofence(now)
        EventReceiver.ACTION_MOTION -> Event.MotionStarted(intent.getBooleanExtra(EXTRA_VEHICLE, false), now)
        else -> null
    }

    override fun onDestroy() {
        if (watching) unregisterReceiver(locationMode)
        wifi.stop()
        location.stop()
        sensor.set(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun send(event: Event, startId: Int = 0) {
        events.trySend(Command(event, startId))
    }

    private fun watch() {
        watching = true
        registerReceiver(locationMode, IntentFilter(LocationManager.MODE_CHANGED_ACTION), RECEIVER_NOT_EXPORTED)
        motion.start()
        wifi.start()
        AppGraph.get(this).diagnosis.serviceStarted()
        // What could not be sent before goes out now.
        AppGraph.get(this).send()
    }

    private fun unwatch() {
        watching = false
        unregisterReceiver(locationMode)
        wifi.stop()
        location.stop()
        motion.stop()
        geofence.stop()
        sensor.set(false)
    }

    private fun handle(command: Command) {
        val event = command.event
        runtime.dispatch(event)
        val state = store.load()
        // Also in release builds: the diagnostics need the times. No network names, no positions.
        EventLog(this).add(event.at, describe(event, state.gps.name, state.placeIds.size))
        if (state.sharing) {
            updateNotification()
            if (!watching) watch()
        } else {
            if (watching) unwatch()
            // Does nothing if a newer start is already waiting.
            if (command.startId != 0) stopSelf(command.startId)
        }
    }

    private fun describe(event: Event, gps: String, places: Int): String {
        val detail = when (event) {
            is Event.MotionStarted -> if (event.vehicle) " vehicle" else " on foot"
            is Event.NewFix -> " ±${event.fix.accuracy.toInt()} m"
            else -> ""
        }
        return "${event.javaClass.simpleName}$detail → GPS $gps, places $places"
    }

    private fun execute(effect: Effect) {
        when (effect) {
            is Effect.SetGps -> location.set(effect.mode)
            is Effect.SetTimer -> setTimer(effect.at)
            is Effect.WatchArea -> geofence.watch(effect.lat, effect.lon, effect.radius)
            is Effect.LearnBssid -> AppGraph.get(this).run {
                deviceStore.addBssid(effect.place.circleId, effect.place.id, effect.wifi)
                send()
            }
            is Effect.SetSensor -> sensor.set(effect.on)
            is Effect.Report -> Unit
        }
    }

    /** The alarm wakes a sleeping device but may be late; while awake the delay is on time. */
    private fun setTimer(at: Long?) {
        alarm.set(at)
        timer?.cancel()
        timer = at?.let {
            scope.launch {
                delay((it - System.currentTimeMillis()).coerceAtLeast(0) + TIMER_SLACK)
                send(Event.TimerFired(System.currentTimeMillis()))
            }
        }
    }

    /** Fails if the location permission was taken away. */
    private fun goForeground(): Boolean = runCatching {
        createChannel()
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        getSystemService(NotificationManager::class.java).cancel(STOPPED_ID)
    }.isSuccess

    private fun createChannel() = getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, text(R.string.channel_tracking), NotificationManager.IMPORTANCE_LOW),
    )

    /** Says that sharing is on and, if something is in its way, what. */
    private fun notification(): Notification {
        val problems = problems(deviceState(this), AppGraph.get(this).deviceStore.blocked)
            .joinToString { text(it.text) }
        val builder = builder().setContentTitle(text(R.string.notification_sharing)).setOngoing(true)
        if (problems.isNotEmpty()) {
            builder.setContentText(problems).setStyle(Notification.BigTextStyle().bigText(problems))
        }
        return builder.build()
    }

    private fun builder(): Notification.Builder {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
    }

    private fun updateNotification() =
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())

    /** Without the location permission there is no service, so an ordinary notification has to tell. */
    internal fun reportStopped() {
        createChannel()
        val notification = builder().setContentTitle(text(R.string.notification_stopped)).build()
        getSystemService(NotificationManager::class.java).notify(STOPPED_ID, notification)
    }

    companion object {
        private const val ACTION_START = "de.pnientiedt.owncircle.START"
        private const val ACTION_STOP = "de.pnientiedt.owncircle.STOP"
        private const val ACTION_REFRESH = "de.pnientiedt.owncircle.REFRESH"
        private const val ACTION_PLACES = "de.pnientiedt.owncircle.PLACES"
        private const val EXTRA_PLACES = "places"
        private const val EXTRA_VEHICLE = "vehicle"
        private const val CHANNEL = "tracking"
        private const val NOTIFICATION_ID = 1
        private const val STOPPED_ID = 2
        private const val WAKE_MILLIS = 5_000L
        private const val TIMER_SLACK = 50L

        /** Switches sharing on, or brings the service back if it is already on. */
        fun start(context: Context) {
            launch(context, intent(context, ACTION_START))
        }

        fun stop(context: Context) {
            if (mayRun(context)) {
                launch(context, intent(context, ACTION_STOP))
                return
            }
            // Without the permission there is no service to ask.
            val store = StateStore(context)
            store.save(store.load().copy(sharing = false))
        }

        /** Lets the running service look at the situation again, for its notification. */
        fun refresh(context: Context) {
            if (StateStore(context).load().sharing) launch(context, intent(context, ACTION_REFRESH))
        }

        /** False if the places could not be handed to the service. */
        fun setPlaces(context: Context, places: List<Place>): Boolean =
            launch(context, intent(context, ACTION_PLACES).putExtra(EXTRA_PLACES, Json.encodeToString(places)))

        fun deliver(context: Context, action: String, vehicle: Boolean = false) {
            if (StateStore(context).load().sharing) {
                launch(context, intent(context, action).putExtra(EXTRA_VEHICLE, vehicle))
            }
        }

        private fun mayRun(context: Context) =
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        private fun intent(context: Context, action: String) =
            Intent(context, TrackingService::class.java).setAction(action)

        private fun launch(context: Context, intent: Intent): Boolean {
            // A location service that cannot go to the foreground would crash the app.
            if (!mayRun(context)) return false
            // Android refuses starts from the background in rare cases; the next event tries again.
            return runCatching { context.startForegroundService(intent) }.isSuccess
        }
    }
}
