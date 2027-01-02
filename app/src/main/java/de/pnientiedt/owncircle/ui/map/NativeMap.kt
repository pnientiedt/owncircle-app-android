package de.pnientiedt.owncircle.ui.map

import android.os.Bundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

    // All persons fit in when the map is opened, and again if what lies over it changes, as long as
    // the person has not moved the map. After that the view belongs to them.
    var moved by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density
    val fontScale = LocalDensity.current.fontScale
    var creditHeight by remember { mutableFloatStateOf(0f) }
    // The map has its view: from then on it may be seen.
    var framed by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val words = measureWords()
    fun MapLibreMap.fit() {
        val kept = roomFor(
            content.persons, content.covered.top.toFloat(), content.covered.bottom.toFloat(), height / density,
            creditHeight, fontScale, words,
        )
        if (height > 0 && showAll(content, MapPadding((kept.side * density).toInt(), (kept.top * density).toInt(), (kept.bottom * density).toInt()))) {
            framed = true
        }
    }
    LaunchedEffect(map) {
        map?.addOnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) moved = true
        }
    }
    // Not only once the style is there: the camera is set before anything is drawn. Again when what the
    // server says now has replaced what was kept.
    LaunchedEffect(map, styled, frameSpots(content).isEmpty(), content.persons.isEmpty(), content.covered, creditHeight, size, content.fresh) {
        val ready = map ?: return@LaunchedEffect
        if (!moved) ready.fit()
    }
    LaunchedEffect(camera.request) {
        val ready = map ?: return@LaunchedEffect
        if (camera.request == 0) return@LaunchedEffect
        moved = false
        ready.fit()
    }

    Box(modifier.clipToBounds()) {
        AndroidView({ view }, Modifier.fillMaxSize().onSizeChanged { size = it })
        if (mapHidden(framed, content)) Box(Modifier.fillMaxSize().background(LocalOwnColors.current.grund))
        map?.takeIf { (styled || framed) && !mapHidden(framed, content) }?.let { Overlay(it, content, native.frame) }
        // Above the sheet, where it stays readable.
        MapCredit(
            Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = (content.covered.bottom + 4).dp)
                .onSizeChanged { creditHeight = it.height / density },
        )
    }
}

/** Whose map this is. */
@Composable
internal fun MapCredit(modifier: Modifier = Modifier) {
    // The end belongs to the button, which the second line would run under.
    CreditText(modifier.padding(start = 8.dp, end = 76.dp))
}

/** The words about the source, on a ground of their own: they are read whatever the map shows there. */
@Composable
internal fun CreditText(modifier: Modifier = Modifier) {
    Text(
        MAP_SOURCE,
        modifier
            .testTag("credit")
            .background(LocalOwnColors.current.flaeche.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp),
        style = OwnType.menue.copy(fontSize = 10.sp),
        color = LocalOwnColors.current.leise,
    )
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

private data class MapPadding(val side: Int, val top: Int, val bottom: Int)

/** At least this far apart in degrees, so that one spot does not zoom in to the last brick. */
private const val LEAST_SPAN = 0.004

private fun MapLibreMap.showAll(content: MapContent, padding: MapPadding): Boolean {
    val spots = frameSpots(content)
    if (spots.isEmpty()) return false
    val south = spots.minOf { it.first }
    val north = spots.maxOf { it.first }
    val west = spots.minOf { it.second }
    val east = spots.maxOf { it.second }
    val lat = maxOf(0.0, LEAST_SPAN - (north - south)) / 2
    val lon = maxOf(0.0, LEAST_SPAN - (east - west)) / 2
    val bounds = LatLngBounds.from(north + lat, east + lon, south - lat, west - lon)
    // More than the map is high cannot be left free.
    val room = (height * 0.95f).toInt()
    val used = padding.top + padding.bottom
    val share = if (room > 0 && used > room) room.toFloat() / used else 1f
    // Nor much more than a third of its width at each side, however wide the words are.
    val side = if (width > 0) minOf(padding.side, (width * 0.35f).toInt()) else padding.side
    moveCamera(
        CameraUpdateFactory.newLatLngBounds(
            bounds, side, (padding.top * share).toInt(), side, (padding.bottom * share).toInt(),
        ),
    )
    return true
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
                drawCircle(colors.place(place.color), size, centre, style = Stroke(2.dp.toPx()))
            }
            content.ways.forEach { way ->
                val path = Path()
                way.points.forEachIndexed { index, at ->
                    val spot = point(at.lat, at.lon)
                    if (index == 0) path.moveTo(spot.x, spot.y) else path.lineTo(spot.x, spot.y)
                }
                // Round dots, 13 apart.
                val dots = PathEffect.dashPathEffect(floatArrayOf(0.1f, 13.dp.toPx()))
                drawPath(
                    path,
                    colors.person(way.color),
                    style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dots),
                )
            }
            content.persons.forEach { person ->
                val accuracy = person.accuracy ?: return@forEach
                val centre = point(person.lat, person.lon).let { Offset(it.x, it.y) }
                val around = radius(person.lat, person.lon, accuracy.toDouble())
                drawCircle(colors.person(person.color).copy(alpha = 0.1f), around, centre)
                if (person.id == content.picked) {
                    drawCircle(colors.person(person.color), around, centre, style = Stroke(2.dp.toPx()))
                }
            }
        }
        content.places.filter { it.labelled }.forEach { place ->
            val centre = point(place.lat, place.lon)
            val below = radius(place.lat, place.lon, place.radius)
            Label(place.name, Modifier.centredAt(centre.x, centre.y + below))
        }
        PersonMarkers(
            content.persons,
            content.persons.map { person -> point(person.lat, person.lon).let { it.x to it.y } },
            content.pick,
        )
    }
}

private val LABEL_SIDE = 10.dp
private val LABEL_END = 3.dp

private val labelStyle @Composable get() = OwnType.klein.copy(fontWeight = FontWeight.SemiBold)

/**
 * How big words over the map are, wrapped as their label will wrap them. Each text is measured once
 * for a size of text, not again while the map moves.
 */
@Composable
internal fun measureWords(): Measure {
    val measurer = rememberTextMeasurer()
    val style = labelStyle
    val density = LocalDensity.current
    val known = remember(measurer, style, density) { HashMap<Pair<String, Float>, Pair<Float, Float>>() }
    return { text, most ->
        known.getOrPut(text to most) {
            val wide = with(density) { (most.dp - LABEL_SIDE * 2).roundToPx() }
            val size = measurer.measure(text, style, constraints = Constraints(maxWidth = wide)).size
            with(density) {
                (size.width.toDp() + LABEL_SIDE * 2).value to (size.height.toDp() + LABEL_END * 2).value
            }
        }
    }
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier, most: Dp = LABEL_MOST.dp, border: BorderStroke? = null) =
    // No wider than drawn: with large text the words wrap.
    Surface(modifier.widthIn(max = most), shape = CircleShape, color = LocalOwnColors.current.flaeche, border = border) {
        Text(
            text,
            Modifier.padding(horizontal = LABEL_SIDE, vertical = LABEL_END),
            style = labelStyle,
            textAlign = TextAlign.Center,
        )
    }

/** Puts the middle of what follows on a point of the map. */
internal fun Modifier.centredAt(x: Float, y: Float) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(placeable.width, placeable.height) {
        placeable.place(IntOffset(x.roundToInt() - placeable.width / 2, y.roundToInt() - placeable.height / 2))
    }
}
