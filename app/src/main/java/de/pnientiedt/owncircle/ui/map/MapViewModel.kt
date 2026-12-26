package de.pnientiedt.owncircle.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.Config
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.live.LiveCircle
import de.pnientiedt.owncircle.ui.ScreenModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import java.time.ZoneId

private const val TODAY_MILLIS = 5 * 60_000L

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

    /** The segments of today by person. */
    var today by mutableStateOf(emptyMap<String, List<Segment>>())
        private set
    private var todayOf: String? = null
    private var todayAt = 0L

    fun select(id: String) {
        preferences.edit { putString("circle", id) }
        _selected.value = id
    }

    /** While the map is visible; the connection ends when this is cancelled. */
    suspend fun watch() {
        try {
            // The last known state is there before the server has answered.
            _selected.value?.let(live::start)
            load()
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
            awaitCancellation()
        } finally {
            live.stop()
        }
    }

    private suspend fun load() {
        if (styles == null) {
            styles = quietly { config().mapStyles }
            stylesAsked = true
        }
        attempt {
            val mine = backend.me().circles
            circles = mine
            val id = _selected.value.takeIf { chosen -> mine.any { it.id == chosen } } ?: mine.firstOrNull()?.id
            if (id != _selected.value) {
                circle = null
                if (id != null) select(id) else _selected.value = null
            }
            // Colours and places may have changed since the last look.
            if (id != null) circle = backend.circle(id)
        }
    }

    private suspend fun details(id: String) = attempt { circle = backend.circle(id) }

    private suspend fun loadToday(id: String) {
        if (id == todayOf && now() - todayAt < TODAY_MILLIS) return
        if (id != todayOf) today = emptyMap()
        val loaded = quietly { backend.today(id, ZoneId.systemDefault().id) } ?: return
        today = loaded.members.associate { it.personId to it.segments }
        todayOf = id
        todayAt = now()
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
