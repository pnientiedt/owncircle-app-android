package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.PlaceInput
import de.pnientiedt.owncircle.api.SearchHit
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.tracking.Fix
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.PlaceMatcher
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.WifiId
import de.pnientiedt.owncircle.tracking.WifiSuggestion
import kotlinx.coroutines.CancellationException
import java.util.UUID
import kotlin.math.cos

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
    /** Being made, not stored yet. */
    val fresh: Boolean = false,
    /** Where one is, as far as a good position says. */
    val own: GeoPoint? = null,
    /** At whose position the new place was started. */
    val origin: Origin? = null,
    /** How many metres one dp of the map stands for. */
    val scale: Double = metersPerDp(radius),
    /** Networks seen there; [choices] says which to add (true) or never to offer again (false). */
    val suggestions: List<WifiSuggestion> = emptyList(),
    val choices: Map<String, Boolean> = emptyMap(),
) {
    val symbol: PlaceIcon get() = picked ?: PlaceIcon.of(icon, home)

    /** The connected network as far as it belongs to this place: a new one only if one is there. */
    val connected: WifiId?
        get() = wifi.takeIf {
            !fresh || own != null && PlaceMatcher.distance(own.lat, own.lon, lat, lon) <= radius
        }
}

/** Whose position a new place was started at, and how good that was. */
data class Origin(val name: String, val lastSeen: Long?, val accuracy: Float?)

/** What the address search has found: nothing yet while it runs. */
sealed interface Search {
    data object Running : Search
    data class Hits(val hits: List<SearchHit>) : Search
    data class Failed(val busy: Boolean) : Search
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

    /** What is typed into the search; it is only sent when submitted. */
    var query by mutableStateOf("")

    var found by mutableStateOf<Search?>(null)
        private set

    private var searches = 0

    /**
     * A new place where one stands. Without a good position the map shows the circle with its places
     * and [around], and the person moves it to where the place is.
     */
    suspend fun startNewPlace(around: List<GeoPoint> = emptyList()) = attempt {
        draft = null
        val turn = leaveSearch()
        val fix = currentFix()
        if (turn != turns) return@attempt
        val good = fix?.takeIf { it.accuracy <= MAX_ACCURACY }
        draft = if (good != null) {
            fresh(good.lat, good.lon).copy(own = GeoPoint(good.lat, good.lon))
        } else {
            val points = places.map { GeoPoint(it.lat, it.lon) } + around
            overview(points.ifEmpty { listOfNotNull(fix?.let { GeoPoint(it.lat, it.lon) }) })
        }
    }

    /** A new place in the circle another screen shows, with the places it has. */
    suspend fun startNewPlace(circleId: String, known: List<Place>, around: List<GeoPoint> = emptyList()) {
        selected = circleId
        places = known
        startNewPlace(around)
    }

    /** A new place at a chosen spot: at somebody, or where somebody stayed. */
    suspend fun startPlaceAt(circleId: String, known: List<Place>, lat: Double, lon: Double, origin: Origin? = null) {
        selected = circleId
        places = known
        message = null
        val turn = leaveSearch()
        val made = fresh(lat, lon).copy(origin = origin)
        draft = made
        // Only to know whether the connected network belongs there.
        val fix = currentFix()?.takeIf { it.accuracy <= MAX_ACCURACY } ?: return
        if (turn == turns) draft = draft?.copy(own = GeoPoint(fix.lat, fix.lon))
    }

    private fun fresh(lat: Double, lon: Double): Draft {
        val wifi = currentWifi()
        return Draft(
            id = UUID.randomUUID().toString(),
            name = "",
            lat = lat,
            lon = lon,
            radius = TrackingConfig().defaultRadius,
            home = false,
            wifis = emptyList(),
            wifi = wifi,
            useWifi = wifi != null,
            fresh = true,
        )
    }

    /** All of [points] on the map; without any, the whole of Germany. */
    private fun overview(points: List<GeoPoint>): Draft {
        if (points.isEmpty()) return fresh(51.2, 10.4).copy(scale = 2500.0)
        val south = points.minOf { it.lat }
        val north = points.maxOf { it.lat }
        val west = points.minOf { it.lon }
        val east = points.maxOf { it.lon }
        val lat = (south + north) / 2
        val height = (north - south) * METERS_PER_DEGREE
        val width = (east - west) * METERS_PER_DEGREE * cos(Math.toRadians(lat))
        return fresh(lat, (west + east) / 2).let {
            it.copy(scale = maxOf(it.scale, height / OVERVIEW_DP, width / OVERVIEW_DP))
        }
    }

    /** The map was moved under the pin. */
    fun move(lat: Double, lon: Double, scale: Double) {
        draft = draft?.copy(lat = lat, lon = lon, scale = scale)
    }

    /** The map follows the size of the circle. */
    fun radius(meters: Double) {
        val current = draft ?: return
        // A map that shows more than the circle needs, such as the overview, stays as far out.
        val wider = current.scale > fitting(current, current.radius) * 1.01
        val scale = fitting(current, meters)
        draft = current.copy(radius = meters, scale = if (wider) maxOf(current.scale, scale) else scale)
    }

    /** The scale at which a circle of [meters] is drawn: smaller where suggestions take room. */
    private fun fitting(draft: Draft, meters: Double) =
        if (draft.suggestions.isEmpty()) metersPerDp(meters) else maxOf(metersPerDp(meters), meters / SMALL_CIRCLE_DP)

    /** What to do with a suggested network once saved; null: nothing. */
    fun choose(ssid: String, add: Boolean?) {
        draft = draft?.let { it.copy(choices = if (add == null) it.choices - ssid else it.choices + (ssid to add)) }
    }

    suspend fun search(language: String) {
        val wanted = query.trim()
        if (wanted.isEmpty() || draft == null) return
        val search = ++searches
        found = Search.Running
        val result = try {
            Search.Hits(backend.searchAddress(wanted, language))
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignInRequired) {
            failed(e)
            null
        } catch (e: Exception) {
            Search.Failed(busy = e is ApiException && e.status == 429)
        }
        if (search == searches) found = result
    }

    /** The pin goes to the hit; the name is left to the person. */
    fun choose(hit: SearchHit) {
        val current = draft ?: return
        searches++
        found = null
        draft = current.copy(lat = hit.lat, lon = hit.lon, origin = null, scale = fitting(current, current.radius))
    }

    fun clearSearch() {
        searches++
        found = null
        query = ""
    }

    /** What is shown changes: no search and no late answer belongs to it. Returns the new turn. */
    private fun leaveSearch(): Int {
        clearSearch()
        return ++turns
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
        leaveSearch()
        draft = null
        message = null
    }

    fun edit(place: Place) {
        leaveSearch()
        val wifi = currentWifi()?.takeIf { connected ->
            place.wifis.none { it.ssid == connected.ssid && connected.bssid in it.bssids }
        }
        // A network the place already knows by name is added at once; a new one only on request.
        val known = wifi != null && place.wifis.any { it.ssid == wifi.ssid }
        draft = Draft(
            place.id, place.name, place.lat, place.lon, place.radius, place.home, place.wifis, wifi, known, place.icon,
            suggestions = if (place.wifis.isEmpty()) place.suggestions else emptyList(),
        ).let {
            // Suggestions take the room of the map.
            it.copy(scale = fitting(it, it.radius))
        }
    }

    suspend fun save() = attempt {
        val edited = draft ?: return@attempt
        val kept = edited.wifis.filter { it.ssid !in edited.removed }
        val added = edited.suggestions.filter { edited.choices[it.ssid] == true }
        val taken = added.fold(kept) { all, found -> found.bssids.fold(all) { list, bssid -> list.with(WifiId(found.ssid, bssid)) } }
        val wifis = edited.connected?.takeIf { edited.useWifi }?.let { taken.with(it) } ?: taken
        val input = PlaceInput(
            edited.name.trim(),
            edited.lat,
            edited.lon,
            edited.radius.coerceIn(MIN_RADIUS, MAX_RADIUS),
            edited.home,
            wifis,
            edited.picked?.id,
            edited.suggestions.map { it.ssid }.filter { edited.choices[it] == false },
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
        private const val METERS_PER_DEGREE = 111_195.0
        /** As much of a phone as the places of an overview have to fit into. */
        private const val OVERVIEW_DP = 280.0
        private const val SMALL_CIRCLE_DP = 60.0
        const val MIN_RADIUS = 50.0
        const val MAX_RADIUS = 2000.0
    }
}
