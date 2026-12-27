package de.pnientiedt.owncircle.live

import android.content.Context
import androidx.core.content.edit
import de.pnientiedt.owncircle.api.Backend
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

enum class LiveMode { LIVE, POLLING, OFFLINE }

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
}

private object NoCache : LiveCache {
    override fun load(circleId: String): Snapshot? = null
    override fun save(circleId: String, snapshot: Snapshot) = Unit
    override fun remove(circleId: String) = Unit
    override fun circles() = emptySet<String>()
}

/** Keeps the last state on the phone, so that it is there at once, with its real times. Never backed up. */
class PreferencesLiveCache(context: Context) : LiveCache {
    private val preferences = context.getSharedPreferences("live", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun load(circleId: String): Snapshot? = preferences.getString(STATE + circleId, null)
        ?.let { runCatching { json.decodeFromString<Snapshot>(it) }.getOrNull() }

    override fun save(circleId: String, snapshot: Snapshot) =
        preferences.edit { putString(STATE + circleId, json.encodeToString(snapshot)) }

    override fun remove(circleId: String) = preferences.edit { remove(STATE + circleId) }

    override fun circles() = preferences.all.keys.filter { it.startsWith(STATE) }.map { it.removePrefix(STATE) }.toSet()

    fun clear() = preferences.edit { clear() }
}

private const val STATE = "state-"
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
    private val cache: LiveCache = NoCache,
) {
    private val _members = MutableStateFlow(emptyList<MemberState>())
    private val _mode = MutableStateFlow(LiveMode.LIVE)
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

    /** Counts starts and stops; what comes from an earlier connection is ignored. */
    @Volatile
    private var generation = 0

    fun start(circleId: String) {
        if (circleId == circle && job?.isActive == true) return
        stop()
        if (circleId != circle) {
            circle = circleId
            val kept = cache.load(circleId)
            _members.value = kept?.members.orEmpty()
            _asOf.value = kept?.asOf
            _mode.value = LiveMode.LIVE
            _failure.value = null
        }
        val own = generation
        job = scope.launch { run(circleId, own) }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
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
            _mode.value = LiveMode.LIVE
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
        _asOf.value = now()
        cache.save(circleId, Snapshot(_members.value, _asOf.value))
    }
}
