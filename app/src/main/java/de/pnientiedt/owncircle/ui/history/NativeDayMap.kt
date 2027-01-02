package de.pnientiedt.owncircle.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.ui.map.mapHidden
import de.pnientiedt.owncircle.ui.map.rememberNativeMap
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style

private const val CLOSE_ZOOM = 15.0

/** The route and the stays of a day, drawn over the map of the server. */
@Composable
fun NativeDayMap(
    content: DayMapContent,
    free: Boolean,
    zoom: Zoom,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val native = rememberNativeMap(texture = true, onFailed) ?: return
    val map = native.map
    var styled by remember { mutableStateOf(false) }
    // The map has its view: from then on it may be seen.
    var framed by remember { mutableStateOf(false) }

    LaunchedEffect(map, free) {
        map?.uiSettings?.setAllGesturesEnabled(free)
        // Turned and tilted maps are of no use here.
        map?.uiSettings?.isRotateGesturesEnabled = false
        map?.uiSettings?.isTiltGesturesEnabled = false
    }
    LaunchedEffect(map, content.style) {
        styled = false
        map?.setStyle(Style.Builder().fromUri(content.style)) {
            styled = true
            native.frame++
        }
    }
    // In the ring the route has to stay within the circle.
    val padding = with(LocalDensity.current) {
        if (free) intArrayOf(48.dp.roundToPx(), 120.dp.roundToPx(), 48.dp.roundToPx(), 240.dp.roundToPx())
        else IntArray(4) { 40.dp.roundToPx() }
    }
    LaunchedEffect(map, styled, content.viewKey, content.view.isEmpty()) {
        val ready = map ?: return@LaunchedEffect
        if (styled && ready.fit(content.view, padding)) framed = true
    }
    LaunchedEffect(zoom.request) {
        if (zoom.request != 0) map?.easeCamera(CameraUpdateFactory.zoomBy(zoom.by.toDouble() * 0.6), 200)
    }

    Box(modifier.clipToBounds()) {
        AndroidView({ native.view }, Modifier.fillMaxSize())
        if (mapHidden(framed)) Box(Modifier.fillMaxSize().background(LocalOwnColors.current.grund))
        if (map != null && styled && framed) Overlay(map, content, free, native.frame)
    }
}

private fun MapLibreMap.fit(view: List<GeoPoint>, padding: IntArray): Boolean {
    val points = view.map { LatLng(it.lat, it.lon) }.distinct()
    val update = when (points.size) {
        0 -> return false
        1 -> CameraUpdateFactory.newLatLngZoom(points.single(), CLOSE_ZOOM - 1)
        else -> CameraUpdateFactory.newLatLngBounds(
            LatLngBounds.Builder().includes(points).build(), padding[0], padding[1], padding[2], padding[3],
        )
    }
    moveCamera(update)
    return true
}

@Composable
private fun Overlay(map: MapLibreMap, content: DayMapContent, free: Boolean, frame: Int) {
    val colors = LocalOwnColors.current
    val projection = map.projection
    fun point(lat: Double, lon: Double) =
        projection.toScreenLocation(LatLng(lat, lon)).let { Offset(it.x, it.y) }

    // Read so that everything is placed again after a camera move.
    frame.let {
        Canvas(Modifier.fillMaxSize()) {
            content.lines.forEach { line ->
                val path = Path()
                line.points.forEachIndexed { index, at ->
                    val spot = point(at.lat, at.lon)
                    if (index == 0) path.moveTo(spot.x, spot.y) else path.lineTo(spot.x, spot.y)
                }
                val alpha = if (line.faded) 0.25f else 1f
                fun stroke(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val halo = if (free) 10.dp else 9.dp
                val width = if (free) 5.5.dp else 5.dp
                drawPath(path, Color.White.copy(alpha = alpha), style = stroke(halo.toPx()))
                drawPath(path, colors.person(content.person).copy(alpha = alpha), style = stroke(width.toPx()))
            }
            content.stays.forEach { stay ->
                val centre = point(stay.lat, stay.lon)
                val radius = when {
                    free -> if (stay.selected) 15.dp else 9.dp
                    else -> if (stay.selected) 8.5.dp else 5.dp
                }.toPx()
                drawCircle(Color.White, radius + (if (free) 3.dp else 2.dp).toPx(), centre)
                drawCircle(stay.color?.let(colors::place) ?: colors.halt, radius, centre)
            }
        }
    }
}
