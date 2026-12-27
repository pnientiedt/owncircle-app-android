package de.pnientiedt.owncircle.ui.map

import android.os.Bundle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val METERS_PER_DEGREE = 111_195.0
private const val CLOSE_ZOOM = 15.0

/**
 * MapLibre with the style of the server; persons, places and accuracy are drawn over it. Its
 * lifecycle follows the screen, so nothing is loaded while it is not visible.
 */
@Composable
fun NativeMap(content: MapContent, camera: Camera, onFailed: () -> Unit, modifier: Modifier = Modifier) {
    val native = rememberNativeMap(texture = false, onFailed) ?: return
    val view = native.view
    val map = native.map
    var styled by remember { mutableStateOf(false) }
    LaunchedEffect(map, content.style) {
        styled = false
        map?.setStyle(Style.Builder().fromUri(content.style)) {
            styled = true
            native.frame++
        }
    }

    // All persons fit in when the map is opened; after that the view belongs to the person.
    var fitted by remember { mutableStateOf(false) }
    // More room at the top, where the circle and the notices lie over the map.
    val padding = with(LocalDensity.current) { MapPadding(48.dp.roundToPx(), 144.dp.roundToPx()) }
    LaunchedEffect(map, styled, content.persons.isEmpty()) {
        val ready = map ?: return@LaunchedEffect
        if (styled && !fitted && content.persons.isNotEmpty()) {
            ready.showAll(content, padding)
            fitted = true
        }
    }
    LaunchedEffect(camera.request) {
        val ready = map ?: return@LaunchedEffect
        if (camera.request == 0) return@LaunchedEffect
        ready.showAll(content, padding)
    }

    Box(modifier.clipToBounds()) {
        AndroidView({ view }, Modifier.fillMaxSize())
        map?.takeIf { styled }?.let { Overlay(it, content, native.frame) }
        Text(
            "© OpenStreetMap, OpenFreeMap",
            Modifier.align(Alignment.BottomStart).padding(8.dp),
            style = OwnType.menue,
            color = LocalOwnColors.current.leise,
        )
    }
}

/** The native map view and what is known about it. */
internal class NativeMapState(val view: MapView) {
    var map by mutableStateOf<MapLibreMap?>(null)

    /** Counts the camera moves, so that the drawing over the map follows. */
    var frame by mutableIntStateOf(0)
}

/**
 * A map view whose lifecycle follows the screen, so that nothing is loaded while it is not visible.
 * null if there is none to be had; [onFailed] has been told then. Only with [texture] it can be cut
 * to a round shape.
 */
@Composable
internal fun rememberNativeMap(texture: Boolean, onFailed: () -> Unit): NativeMapState? {
    val context = LocalContext.current
    val failed by rememberUpdatedState(onFailed)
    val state = remember {
        // The native library may be missing or refuse to start.
        try {
            MapLibre.getInstance(context)
            val options = MapLibreMapOptions.createFromAttributes(context).textureMode(texture)
            NativeMapState(MapView(context, options).apply { onCreate(Bundle()) })
        } catch (e: Throwable) {
            null
        }
    }
    if (state == null) {
        LaunchedEffect(Unit) { failed() }
        return null
    }
    val view = state.view
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle) {
        view.addOnDidFailLoadingMapListener { failed() }
        view.addOnDidFinishLoadingMapListener { state.frame++ }
        view.getMapAsync { ready ->
            ready.uiSettings.isRotateGesturesEnabled = false
            ready.uiSettings.isTiltGesturesEnabled = false
            ready.uiSettings.isLogoEnabled = false
            ready.uiSettings.isAttributionEnabled = false
            ready.addOnCameraMoveListener { state.frame++ }
            ready.addOnCameraIdleListener { state.frame++ }
            state.map = ready
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        // Adding the observer brings the view to the current state.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }
    return state
}

private data class MapPadding(val side: Int, val top: Int)

private fun MapLibreMap.showAll(content: MapContent, padding: MapPadding) {
    val points = content.persons.map { LatLng(it.lat, it.lon) }.distinct()
    val update = when (points.size) {
        0 -> return
        1 -> CameraUpdateFactory.newLatLngZoom(points.single(), CLOSE_ZOOM - 1)
        else -> CameraUpdateFactory.newLatLngBounds(
            LatLngBounds.Builder().includes(points).build(), padding.side, padding.top, padding.side, padding.side,
        )
    }
    moveCamera(update)
}

@Composable
private fun Overlay(map: MapLibreMap, content: MapContent, frame: Int) {
    val colors = LocalOwnColors.current
    val projection = map.projection
    fun point(lat: Double, lon: Double) = projection.toScreenLocation(LatLng(lat, lon))

    /** The radius in pixels of [meters] around a point. */
    fun radius(lat: Double, lon: Double, meters: Double): Float {
        val centre = point(lat, lon)
        val north = point(lat + meters / METERS_PER_DEGREE, lon)
        return hypot(north.x - centre.x, north.y - centre.y)
    }

    // Read so that everything is placed again after a camera move.
    frame.let {
        Canvas(Modifier.fillMaxSize()) {
            content.places.forEach { place ->
                val centre = point(place.lat, place.lon).let { Offset(it.x, it.y) }
                val size = radius(place.lat, place.lon, place.radius)
                drawCircle(colors.place(place.color).copy(alpha = 0.14f), size, centre)
                drawCircle(colors.place(place.color), size, centre, style = Stroke(1.5.dp.toPx()))
            }
            content.persons.forEach { person ->
                val accuracy = person.accuracy ?: return@forEach
                val centre = point(person.lat, person.lon).let { Offset(it.x, it.y) }
                drawCircle(
                    colors.person(person.color).copy(alpha = 0.1f),
                    radius(person.lat, person.lon, accuracy.toDouble()),
                    centre,
                )
            }
        }
        content.places.forEach { place ->
            val centre = point(place.lat, place.lon)
            val below = radius(place.lat, place.lon, place.radius)
            Label(place.name, Modifier.centredAt(centre.x, centre.y + below))
        }
        val size = with(LocalDensity.current) { 56.dp.toPx() }
        val spots = spread(content.persons.map { person -> point(person.lat, person.lon).let { it.x to it.y } }, size)
        content.persons.zip(spots).forEach { (person, spot) ->
            PersonRing(
                person.name,
                person.color,
                person.state,
                person.label,
                Modifier.centredAt(spot.first, spot.second),
                heading = person.heading,
            )
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier) =
    Surface(modifier, shape = MaterialTheme.shapes.small, color = LocalOwnColors.current.flaeche) {
        Text(text, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = OwnType.menue)
    }

/** Puts the middle of what follows on a point of the map. */
private fun Modifier.centredAt(x: Float, y: Float) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(placeable.width, placeable.height) {
        placeable.place(IntOffset(x.roundToInt() - placeable.width / 2, y.roundToInt() - placeable.height / 2))
    }
}
