package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow

/**
 * The map behind a place: its style, the point, how many metres a dp stands for and how far from the
 * top the point lies. [moved] is told where the person has moved the map to.
 */
typealias PlaceMapSlot = @Composable (
    style: String,
    lat: Double,
    lon: Double,
    metersPerDp: Double,
    centre: Dp,
    moved: (lat: Double, lon: Double, metersPerDp: Double) -> Unit,
    Modifier,
) -> Unit

/** Metres of one dp at zoom 0 on the equator, with the tiles of 512 MapLibre counts in. */
private const val METERS_AT_ZOOM_0 = 78_271.517

private fun zoomAt(lat: Double, metersPerDp: Double) =
    ln(METERS_AT_ZOOM_0 * cos(Math.toRadians(lat)) / metersPerDp) / ln(2.0)

private fun scaleAt(lat: Double, zoom: Double) = METERS_AT_ZOOM_0 * cos(Math.toRadians(lat)) / 2.0.pow(zoom)

/** The surroundings of a place, to be moved under the pin that is drawn over it. */
@Composable
fun NativePlaceMap(
    style: String,
    lat: Double,
    lon: Double,
    metersPerDp: Double,
    centre: Dp,
    moved: (Double, Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val native = rememberNativeMap(texture = true, onFailed = {}) ?: return
    val map = native.map
    val density = LocalDensity.current.density
    val told by rememberUpdatedState(moved)
    var height by remember { mutableIntStateOf(0) }
    LaunchedEffect(map, style) { map?.setStyle(Style.Builder().fromUri(style)) }
    DisposableEffect(map) {
        var byHand = false
        val started = MapLibreMap.OnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) byHand = true
        }
        val idle = MapLibreMap.OnCameraIdleListener {
            val position = map?.cameraPosition ?: return@OnCameraIdleListener
            val target = position.target ?: return@OnCameraIdleListener
            if (byHand) told(target.latitude, target.longitude, scaleAt(target.latitude, position.zoom))
            byHand = false
        }
        map?.addOnCameraMoveStartedListener(started)
        map?.addOnCameraIdleListener(idle)
        onDispose {
            map?.removeOnCameraMoveStartedListener(started)
            map?.removeOnCameraIdleListener(idle)
        }
    }
    LaunchedEffect(map, lat, lon, metersPerDp, centre, height) {
        val ready = map ?: return@LaunchedEffect
        if (height == 0) return@LaunchedEffect
        // The padding puts the target where the pin is drawn.
        val off = 2.0 * centre.value * density - height
        val position = CameraPosition.Builder()
            .target(LatLng(lat, lon))
            .zoom(zoomAt(lat, metersPerDp))
            .padding(0.0, maxOf(0.0, off), 0.0, maxOf(0.0, -off))
            .build()
        ready.moveCamera(CameraUpdateFactory.newCameraPosition(position))
    }
    Box(modifier.clipToBounds().onSizeChanged { height = it.height }) {
        AndroidView({ native.view }, Modifier.fillMaxSize())
    }
}
