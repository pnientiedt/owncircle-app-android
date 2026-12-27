package de.pnientiedt.owncircle.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.pnientiedt.owncircle.domain.GeoPoint

/** A way of the day; the others step back while one segment is chosen. */
data class DayLine(val points: List<GeoPoint>, val faded: Boolean)

/** A stay; [color] is the number of the place, null outside of the places. */
data class DayStay(val lat: Double, val lon: Double, val color: Int?, val selected: Boolean, val title: String)

/** [view] has to fit in; it is looked at again when [viewKey] changes. */
data class DayMapContent(
    val style: String,
    val person: Int,
    val lines: List<DayLine>,
    val stays: List<DayStay>,
    val view: List<GeoPoint>,
    val viewKey: String,
)

/** A new [request] zooms by [by] steps. */
data class Zoom(val request: Int = 0, val by: Int = 0)

/** The map of a day, free to move or not; it calls [onFailed] if it cannot be shown. */
typealias DayMapSlot =
    @Composable (DayMapContent, free: Boolean, Zoom, onFailed: () -> Unit, Modifier) -> Unit
