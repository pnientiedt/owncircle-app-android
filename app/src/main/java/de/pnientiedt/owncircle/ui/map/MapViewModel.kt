package de.pnientiedt.owncircle.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.Config
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.live.LiveCircle
import de.pnientiedt.owncircle.ui.ScreenModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.ZoneId

private const val TODAY_MILLIS = 5 * 60_000L
private const val RETRY_MILLIS = 30_000L

class MapViewModel(
    context: Context,
    private val backend: Backend,
    private val config: suspend () -> Config,
    val live: LiveCircle,
    val now: () -> Long,
) : ScreenModel() {
    private val preferences = context.applicationContext.getSharedPreferences("live", Context.MODE_PRIVATE)
    private val _selected = MutableStateFlow(preferences.getString("circle", null))

    /** The circle on the map. */
    val selected: StateFlow<String?> = _selected

    /** null until the backend has said. */
    var circles by mutableStateOf<List<CircleRef>?>(null)
        private set
    var circle by mutableStateOf<Circle?>(null)
        private set
    var styles by mutableStateOf<MapStyles?>(null)
        private set

    /** The settings of the server were asked for, whether it answered or not. */
    var stylesAsked by mutableStateOf(false)
        private set

    /** The person tapped on the map, whose card is shown. */
    var picked by mutableStateOf<String?>(null)

    /** The segments of today by person. */
    var today by mutableStateOf(emptyMap<String, List<Segment>>())
        private set
    /** Where each person was seen since their last place, by person. */
    var trails by mutableStateOf(emptyMap<String, List<Fix>>())
        private set
    private var todayOf: String? = null
    private var todayAt = 0L
    private val askedFor = mutableSetOf<String>()

    /** The person signed in, as far as the backend has said. */
    var self by mutableStateOf(preferences.getString("self", null))
        private set

    /** The colour of the own person, for the card under "Me"; kept for a start without the map. */
    val ownColor: Int
        get() = circle?.members?.firstOrNull { it.personId == self }?.color ?: preferences.getInt("color", 0)

    private fun show(loaded: Circle) {
        circle = loaded
        loaded.members.firstOrNull { it.personId == self }?.let { preferences.edit { putInt("color", it.color) } }
    }

    fun select(id: String) {
        picked = null
        preferences.edit { putString("circle", id) }
        _selected.value = id
    }

    /** While the map is visible; the connection ends when this is cancelled. */
    suspend fun watch() {
        try {
            // The last known state is there before the server has answered.
            _selected.value?.let(live::start)
            load()
            coroutineScope {
                // Without the circles there may be nothing to show at all.
                launch {
                    while (circles == null) {
                        delay(RETRY_MILLIS)
                        load()
                    }
                }
                launch {
                    live.members.collect { members ->
                        trails = members.associate { it.personId to trail(trails[it.personId].orEmpty(), it) }
                    }
                }
                launch { live.members.collect(::newcomers) }
                _selected.collectLatest { id ->
                    if (id == null) {
                        live.stop()
                        return@collectLatest
                    }
                    live.start(id)
                    if (circle?.id != id) details(id)
                    while (true) {
                        loadToday(id)
                        delay(TODAY_MILLIS - (now() - todayAt).coerceIn(0, TODAY_MILLIS - 1))
                    }
                }
            }
        } finally {
            live.stop()
        }
    }

    /** The person has left this circle, or was removed from it. */
    fun left(id: String) {
        val others = circles?.filter { it.id != id }
        circles = others
        live.forget(id)
        if (_selected.value != id) return
        circle = null
        picked = null
        today = emptyMap()
        trails = emptyMap()
        todayOf = null
        val next = others?.firstOrNull()?.id
        if (next != null) {
            select(next)
        } else {
            preferences.edit { remove("circle") }
            _selected.value = null
        }
    }

    /** An expired sign in is more than a missing connection: it says so and offers the way back. */
    fun liveFailed(error: Exception?) {
        if (error is SignInRequired) {
            failed(error)
        } else if (error == null && message == R.string.error_sign_in_again) {
            message = null
        }
    }

    private suspend fun load() {
        if (styles == null) {
            styles = quietly { config().mapStyles }
            stylesAsked = true
        }
        attempt {
            val me = backend.me()
            val mine = me.circles
            self = me.personId
            preferences.edit { putString("self", me.personId) }
            // Also circles looked at before a restart, of which only the kept state knows.
            val known = circles.orEmpty().map { it.id } + listOfNotNull(_selected.value) + live.kept()
            circles = mine
            (known - mine.map { it.id }.toSet()).distinct().forEach(::left)
            val id = _selected.value ?: mine.firstOrNull()?.id ?: return@attempt
            if (id != _selected.value) select(id)
            // Colours and places may have changed since the last look.
            show(backend.circle(id))
        }
    }

    private suspend fun details(id: String) = attempt { show(backend.circle(id)) }

    /** Somebody who joined while the map is open has no colour yet. Asked once for each. */
    private suspend fun newcomers(members: List<MemberState>) {
        val shown = circle?.takeIf { it.id == _selected.value } ?: return
        val new = members.map { it.personId } - shown.members.map { it.personId }.toSet() - askedFor
        if (new.isEmpty()) return
        askedFor += new
        circle = quietly { backend.circle(shown.id) } ?: return
    }

    private suspend fun loadToday(id: String) {
        if (id == todayOf && now() - todayAt in 0 until TODAY_MILLIS) return
        if (id != todayOf) today = emptyMap()
        val loaded = quietly { backend.today(id, ZoneId.systemDefault().id) }
        // Also after a failure: never more often than every five minutes.
        todayOf = id
        todayAt = now()
        if (loaded != null) today = loaded.members.associate { it.personId to it.segments }
    }

    /** For what the map can do without. */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
