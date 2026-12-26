package de.pnientiedt.owncircle.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.pnientiedt.owncircle.domain.PersonState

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
)

data class MapPlace(val name: String, val color: Int, val lat: Double, val lon: Double, val radius: Double)

data class MapContent(val style: String, val persons: List<MapPerson>, val places: List<MapPlace>)

/** Where to look: a new [request] moves the map, to [focus] or so that all persons fit. */
data class Camera(val request: Int = 0, val focus: String? = null)

/** The map itself; it calls [onFailed] if it cannot be shown. */
typealias MapSlot = @Composable (MapContent, Camera, onFailed: () -> Unit, Modifier) -> Unit
