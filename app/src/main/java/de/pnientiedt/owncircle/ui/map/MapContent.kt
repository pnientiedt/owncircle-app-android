package de.pnientiedt.owncircle.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.domain.PersonState

/** Who the map comes from; OpenFreeMap asks for all three on every map. */
internal const val MAP_SOURCE = "© OpenMapTiles, © OpenStreetMap, OpenFreeMap"

data class MapPerson(
    val id: String,
    val name: String,
    val color: Int,
    val state: PersonState,
    val lat: Double,
    val lon: Double,
    val accuracy: Float?,
    val heading: Float?,
    /** For screen readers. */
    val label: String,
    /** The words under the marker. */
    val caption: String = "",
)

data class MapPlace(
    val name: String,
    val color: Int,
    val lat: Double,
    val lon: Double,
    val radius: Double,
    /** false while somebody is there: the words under the marker name the place then. */
    val labelled: Boolean = true,
)

/** The way somebody has come since their last stay. */
data class MapWay(val color: Int, val points: List<GeoPoint>)

/** How much of the map lies under other things at the top and at the bottom, in dp. */
data class Covered(val top: Int = 0, val bottom: Int = 0)

data class MapContent(
    val style: String,
    val persons: List<MapPerson>,
    val places: List<MapPlace>,
    val ways: List<MapWay> = emptyList(),
    val covered: Covered = Covered(),
    /** The tapped person, whose accuracy is outlined. */
    val picked: String? = null,
    /** A person was tapped. */
    val pick: (String) -> Unit = {},
    /** It is what the server says now, not what was kept. */
    val fresh: Boolean = false,
    /** There is no connection: nothing newer is to be waited for. */
    val offline: Boolean = false,
)

/** What the view is chosen by: the persons, and the places once no persons are to be waited for. */
internal fun frameSpots(content: MapContent): List<Pair<Double, Double>> = content.persons.map { it.lat to it.lon }
    .ifEmpty { if (content.fresh || content.offline) content.places.map { it.lat to it.lon } else emptyList() }

/** Only the ground is shown until the map has its view, so that the whole world is never seen. */
internal fun mapHidden(framed: Boolean) = !framed

/** A new [request] moves the map so that all persons fit. */
data class Camera(val request: Int = 0)

/** The map itself; it calls [onFailed] if it cannot be shown. */
typealias MapSlot = @Composable (MapContent, Camera, onFailed: () -> Unit, Modifier) -> Unit
