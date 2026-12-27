package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.PlaceInput
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.tracking.Fix
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.WifiId
import java.util.UUID

/** A place being made or edited. [wifi] is the connected one, offered to be added. */
data class Draft(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val radius: Double,
    val home: Boolean,
    val wifis: List<PlaceWifi>,
    val wifi: WifiId?,
    val useWifi: Boolean,
    /** The symbol the place has, as the server says. */
    val icon: String? = null,
    /** A newly chosen one; only that is sent. */
    val picked: PlaceIcon? = null,
    /** Stored networks to be dropped on saving; until then they can be taken back. */
    val removed: Set<String> = emptySet(),
) {
    val symbol: PlaceIcon get() = picked ?: PlaceIcon.of(icon, home)
}

/** The order places are listed in: home, then by name. */
fun List<Place>.homeFirst(): List<Place> = sortedWith(compareBy({ !it.home }, { it.name.lowercase() }))

class PlacesViewModel(
    private val backend: Backend,
    private val currentFix: suspend () -> Fix?,
    private val currentWifi: () -> WifiId?,
    private val onChanged: () -> Unit,
) : ScreenModel() {
    var circles by mutableStateOf(emptyList<CircleRef>())
        private set
    var selected by mutableStateOf<String?>(null)
        private set
    var places by mutableStateOf(emptyList<Place>())
        private set
    var draft by mutableStateOf<Draft?>(null)

    /** Counts what the person opened or left, so that a late new place does not take over. */
    private var turns = 0

    suspend fun load() = attempt { reload() }

    suspend fun select(circleId: String) = attempt {
        selected = circleId
        draft = null
        turns++
        reload()
    }

    private suspend fun reload() {
        circles = backend.me().circles
        selected = selected.takeIf { id -> circles.any { it.id == id } } ?: circles.firstOrNull()?.id
        places = selected?.let { backend.circle(it).places.homeFirst() }.orEmpty()
    }

    /** A new place is where one stands, so the position has to be fresh and good. */
    suspend fun startNewPlace() = attempt {
        draft = null
        val turn = ++turns
        val fix = currentFix()
        if (turn != turns) return@attempt
        if (fix == null || fix.accuracy > MAX_ACCURACY) {
            message = R.string.hint_position
            return@attempt
        }
        val wifi = currentWifi()
        draft = Draft(
            id = UUID.randomUUID().toString(),
            name = "",
            lat = fix.lat,
            lon = fix.lon,
            radius = TrackingConfig().defaultRadius,
            home = false,
            wifis = emptyList(),
            wifi = wifi,
            useWifi = wifi != null,
        )
    }

    /** A new place in the circle another screen shows, with the places it has. */
    suspend fun startNewPlace(circleId: String, known: List<Place>) {
        selected = circleId
        places = known
        startNewPlace()
    }

    /** A place of the circle another screen shows. */
    fun edit(circleId: String, known: List<Place>, place: Place) {
        selected = circleId
        places = known
        message = null
        edit(place)
    }

    /** Leaves the place without saving. */
    fun close() {
        turns++
        draft = null
        message = null
    }

    fun edit(place: Place) {
        turns++
        val wifi = currentWifi()?.takeIf { connected ->
            place.wifis.none { it.ssid == connected.ssid && connected.bssid in it.bssids }
        }
        // A network the place already knows by name is added at once; a new one only on request.
        val known = wifi != null && place.wifis.any { it.ssid == wifi.ssid }
        draft = Draft(
            place.id, place.name, place.lat, place.lon, place.radius, place.home, place.wifis, wifi, known, place.icon,
        )
    }

    suspend fun save() = attempt {
        val edited = draft ?: return@attempt
        val kept = edited.wifis.filter { it.ssid !in edited.removed }
        val wifis = edited.wifi?.takeIf { edited.useWifi }?.let { kept.with(it) } ?: kept
        val input = PlaceInput(
            edited.name.trim(),
            edited.lat,
            edited.lon,
            edited.radius.coerceIn(MIN_RADIUS, MAX_RADIUS),
            edited.home,
            wifis,
            edited.picked?.id,
        )
        put(edited.id, input)
        draft = null
    }

    /** Not stored yet. */
    fun isNew(draft: Draft): Boolean = places.none { it.id == draft.id }

    /** As the server counts: 0 for home, the others from 1 in the order they were made. */
    fun colorOf(draft: Draft): Int = if (draft.home) {
        0
    } else {
        places.firstOrNull { it.id == draft.id }?.color?.takeIf { it != 0 } ?: (places.count { !it.home } + 1)
    }

    fun askDelete(place: Place) = ask(R.string.confirm_delete_place, place.name) {
        backend.deletePlace(place.circleId, place.id)
        if (draft?.id == place.id) draft = null
        onChanged()
        reload()
    }

    private suspend fun put(placeId: String, input: PlaceInput) {
        backend.putPlace(selected ?: return, placeId, input)
        onChanged()
        reload()
    }

    private fun List<PlaceWifi>.with(wifi: WifiId): List<PlaceWifi> =
        if (any { it.ssid == wifi.ssid }) {
            map { if (it.ssid == wifi.ssid) it.copy(bssids = (it.bssids + wifi.bssid).distinct()) else it }
        } else {
            this + PlaceWifi(wifi.ssid, listOf(wifi.bssid))
        }

    companion object {
        private const val MAX_ACCURACY = 50f
        const val MIN_RADIUS = 50.0
        const val MAX_RADIUS = 2000.0
    }
}
