package de.pnientiedt.owncircle.live

import android.content.Context
import androidx.core.content.edit
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.Stream
import de.pnientiedt.owncircle.api.StreamMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** [CONNECTING]: nothing has been heard yet, so nothing is said to be current. */
enum class LiveMode { CONNECTING, LIVE, POLLING, OFFLINE }

interface LiveSource {
    suspend fun state(circleId: String): List<MemberState>
    suspend fun access(circleId: String): Stream
}

class BackendLiveSource(private val backend: Backend) : LiveSource {
    override suspend fun state(circleId: String) = backend.state(circleId)
    override suspend fun access(circleId: String) = backend.live(circleId)
}

fun interface StreamConnector {
    /** Returns once connected and subscribed; closing disconnects. */
    suspend fun connect(stream: Stream, onMessage: (String) -> Unit, onLost: () -> Unit): AutoCloseable
}

/** The last known state of a circle and when it was current. */
@Serializable
data class Snapshot(val members: List<MemberState>, val asOf: Long?)

interface LiveCache {
    fun load(circleId: String): Snapshot?
    fun save(circleId: String, snapshot: Snapshot)
    fun remove(circleId: String)

    /** The circles something is kept of. */
    fun circles(): Set<String>

    // What else the screens show before the server has answered.
    fun styles(): MapStyles? = null
    fun saveStyles(styles: MapStyles) = Unit

    /** The circles the person is in, as the server said last. */
    fun circleRefs(): List<CircleRef>? = null
    fun saveCircleRefs(circles: List<CircleRef>) = Unit
    fun circle(circleId: String): Circle? = null
    fun saveCircle(circle: Circle) = Unit

    /** The segments by person of [date]; those of another day are none. */
    fun today(circleId: String, date: String): Map<String, List<Segment>>? = null
    fun saveToday(circleId: String, date: String, segments: Map<String, List<Segment>>) = Unit
}

private object NoCache : LiveCache {
    override fun load(circleId: String): Snapshot? = null
    override fun save(circleId: String, snapshot: Snapshot) = Unit
    override fun remove(circleId: String) = Unit
    override fun circles() = emptySet<String>()
}

@Serializable
private data class Today(val date: String, val members: Map<String, List<Segment>>)

/**
 * Keeps the last state on the phone, so that it is there at once, with its real times. Never backed up.
 * Only the last one of each circle; what cannot be read is as if it were not there.
 */
class PreferencesLiveCache(context: Context) : LiveCache {
    private val preferences = context.getSharedPreferences("live", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    /** Counts the times the phone was emptied; see [session]. */
    @Volatile
    private var emptied = 0

    /** Circles left, of which a late answer must not bring anything back. */
    private val left = mutableSetOf<String>()

    /** The sign in has expired: nothing is written until there is one again. */
    @Volatile
    private var distrusted = false

    private inline fun <reified T> read(key: String): T? = preferences.getString(key, null)
        ?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    private inline fun <reified T> write(key: String, value: T, circleId: String? = null) {
        if (distrusted || circleId in left) return
        preferences.edit { putString(key, json.encodeToString(value)) }
    }

    override fun load(circleId: String): Snapshot? = read(STATE + circleId)
    override fun save(circleId: String, snapshot: Snapshot) = write(STATE + circleId, snapshot, circleId)

    override fun remove(circleId: String) {
        left += circleId
        preferences.edit { listOf(STATE, CIRCLE, TODAY).forEach { remove(it + circleId) } }
    }

    override fun circles() = preferences.all.keys.mapNotNull { key ->
        listOf(STATE, CIRCLE, TODAY).firstOrNull { key.startsWith(it) }?.let { key.removePrefix(it) }
    }.toSet()

    override fun styles(): MapStyles? = read(STYLES)
    override fun saveStyles(styles: MapStyles) = write(STYLES, styles)
    override fun circleRefs(): List<CircleRef>? = read(REFS)

    override fun saveCircleRefs(circles: List<CircleRef>) {
        left -= circles.map { it.id }.toSet()
        write(REFS, circles)
    }

    override fun circle(circleId: String): Circle? = read(CIRCLE + circleId)
    override fun saveCircle(circle: Circle) = write(CIRCLE + circle.id, circle, circle.id)

    override fun today(circleId: String, date: String) =
        read<Today>(TODAY + circleId)?.takeIf { it.date == date }?.members

    /** Only what the stripes need: no coordinates, names or addresses. */
    override fun saveToday(circleId: String, date: String, segments: Map<String, List<Segment>>) {
        val stripes = segments.mapValues { (_, day) -> day.map { it.copy(name = null, address = null, lat = null, lon = null) } }
        write(TODAY + circleId, Today(date, stripes), circleId)
    }

    fun clear() {
        emptied++
        left.clear()
        preferences.edit { clear() }
    }

    /** The sign in has expired: what was kept goes away. */
    fun distrust() {
        if (distrusted) return
        distrusted = true
        preferences.edit {
            preferences.all.keys
                .filter { key -> key == STYLES || key == REFS || listOf(STATE, CIRCLE, TODAY).any(key::startsWith) }
                .forEach(::remove)
        }
    }

    fun trust() {
        distrusted = false
    }

    /** For one who shows things now: once the phone has been emptied, it writes nothing any more. */
    fun session(): LiveCache {
        val kept = this
        val own = emptied
        fun valid() = own == emptied
        return object : LiveCache by kept {
            override fun save(circleId: String, snapshot: Snapshot) {
                if (valid()) kept.save(circleId, snapshot)
            }
            override fun saveStyles(styles: MapStyles) {
                if (valid()) kept.saveStyles(styles)
            }
            override fun saveCircleRefs(circles: List<CircleRef>) {
                if (valid()) kept.saveCircleRefs(circles)
            }
            override fun saveCircle(circle: Circle) {
                if (valid()) kept.saveCircle(circle)
            }
            override fun saveToday(circleId: String, date: String, segments: Map<String, List<Segment>>) {
                if (valid()) kept.saveToday(circleId, date, segments)
            }
        }
    }
}

private const val STATE = "state-"
private const val CIRCLE = "view-circle-"
private const val TODAY = "view-today-"
private const val STYLES = "view-styles"
private const val REFS = "view-circles"
private const val POLL_MILLIS = 30_000L
private const val RENEW_BEFORE_MILLIS = 5 * 60_000L

/** A connection that held shorter than this counts as not working. */
private const val STABLE_MILLIS = 10_000L

/**
 * The members of one circle as they are now: over MQTT, and by asking every 30 seconds while that does
 * not work. Runs only between [start] and [stop], that is while the map is visible.
 */
class LiveCircle(
    private val source: LiveSource,
    private val connector: StreamConnector,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    val cache: LiveCache = NoCache,
) {
    private val _members = MutableStateFlow(emptyList<MemberState>())
    private val _mode = MutableStateFlow(LiveMode.CONNECTING)
    private val _asOf = MutableStateFlow<Long?>(null)
    private val _failure = MutableStateFlow<Exception?>(null)
    val members: StateFlow<List<MemberState>> = _members
    val mode: StateFlow<LiveMode> = _mode

    /** When [members] were current last. */
    val asOf: StateFlow<Long?> = _asOf

    /** Why the last attempt failed, null once one has worked. */
    val failure: StateFlow<Exception?> = _failure

    private val json = Json { ignoreUnknownKeys = true }
    private var job: Job? = null
    private var circle: String? = null

    /** What is shown from before has not been confirmed by a state yet. */
    @Volatile
    private var unconfirmed = false

    /** Counts starts and stops; what comes from an earlier connection is ignored. */
    @Volatile
    private var generation = 0

    /** What is kept of the circle, without connecting. */
    fun show(circleId: String) {
        if (circleId == circle) return
        stop()
        circle = circleId
        val kept = cache.load(circleId)
        _members.value = kept?.members.orEmpty()
        _asOf.value = kept?.asOf
        _mode.value = LiveMode.CONNECTING
        _failure.value = null
    }

    fun start(circleId: String) {
        if (circleId == circle && job?.isActive == true) return
        stop()
        show(circleId)
        unconfirmed = _asOf.value != null
        val own = generation
        job = scope.launch { run(circleId, own) }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
        // Without the connection nothing is current; that there is none stays said.
        if (_mode.value != LiveMode.OFFLINE) _mode.value = LiveMode.CONNECTING
    }

    /** The circles something is kept of on this phone. */
    fun kept() = cache.circles()

    /** The person is not in this circle any more: nothing of it stays on the phone. */
    fun forget(circleId: String) {
        if (circle == circleId) {
            stop()
            circle = null
            _members.value = emptyList()
            _asOf.value = null
            _failure.value = null
            _mode.value = LiveMode.CONNECTING
        }
        cache.remove(circleId)
    }

    private suspend fun run(circleId: String, own: Int) {
        while (true) {
            var works = false
            try {
                val access = source.access(circleId)
                val lost = CompletableDeferred<Unit>()
                // Subscribed first and then asked, so that nothing falls in between.
                connector.connect(access, { receive(circleId, own, it) }, { lost.complete(Unit) }).use {
                    val since = now()
                    if (load(circleId)) {
                        _mode.value = LiveMode.LIVE
                        val left = (access.expiresAt - now() - RENEW_BEFORE_MILLIS).coerceAtLeast(POLL_MILLIS)
                        withTimeoutOrNull(left) { lost.await() }
                        works = !lost.isCompleted || now() - since >= STABLE_MILLIS
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _failure.value = e
            }
            if (works) continue
            // Asking instead, and a new attempt to connect every minute.
            repeat(2) {
                _mode.value = if (load(circleId)) LiveMode.POLLING else LiveMode.OFFLINE
                delay(POLL_MILLIS)
            }
        }
    }

    private suspend fun load(circleId: String): Boolean = try {
        val state = source.state(circleId)
        _members.update { known ->
            val before = known.associateBy { it.personId }
            state.map { member -> before[member.personId]?.takeIf { newer(it, member) } ?: member }
        }
        _failure.value = null
        unconfirmed = false
        current(circleId)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        _failure.value = e
        false
    }

    private fun receive(circleId: String, own: Int, text: String) {
        if (own != generation) return
        val message = runCatching { json.decodeFromString<StreamMessage>(text) }.getOrNull() ?: return
        val member = message.member
        when {
            message.type == "removed" -> _members.update { known -> known.filter { it.personId != message.personId } }
            message.type == "member" && member != null -> _members.update { known ->
                val old = known.find { it.personId == member.personId }
                when {
                    old == null -> known + member
                    newer(old, member) -> known
                    else -> known.map { if (it === old) member else it }
                }
            }
            else -> return
        }
        current(circleId)
    }

    /** True if [known] is newer than what came in. */
    private fun newer(known: MemberState, incoming: MemberState): Boolean {
        val mine = known.lastSeen ?: return false
        val theirs = incoming.lastSeen ?: return false
        return theirs < mine
    }

    private fun current(circleId: String) {
        // A single message does not make the rest any newer.
        if (!unconfirmed) _asOf.value = now()
        cache.save(circleId, Snapshot(_members.value, _asOf.value))
    }
}
