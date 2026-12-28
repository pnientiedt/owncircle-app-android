package de.pnientiedt.owncircle.ui.map

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import de.pnientiedt.owncircle.api.Config
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import kotlinx.coroutines.CancellationException
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** An example spot in the old town of Münster; never where the phone is. */
private const val START_LAT = 51.9620
private const val START_LON = 7.6281
private const val START_ZOOM = 14.6

/** Draws the map of the start screen; [shown] once it is complete, [failed] if it cannot be. */
typealias StartMapSlot =
    @Composable (style: String, lat: Double, lon: Double, shown: () -> Unit, failed: () -> Unit, Modifier) -> Unit

/** What lies in the ring of the start screen; only the ground where there is no server to ask. */
val LocalStartMap = staticCompositionLocalOf<@Composable (Modifier) -> Unit> {
    { modifier -> Box(modifier.background(LocalOwnColors.current.grund)) }
}

/**
 * The map behind the people of the start screen, in the style of the server. Nobody waits for it: a
 * calm ground lies there until it is drawn, and stays without a network. It cannot be moved.
 */
@Composable
fun StartMap(
    config: suspend () -> Config,
    modifier: Modifier = Modifier,
    map: StartMapSlot = { style, lat, lon, shown, failed, at -> NativeStartMap(style, lat, lon, shown, failed, at) },
) {
    val colors = LocalOwnColors.current
    var styles by remember { mutableStateOf<Pair<String, String>?>(null) }
    var shown by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        styles = try {
            config().mapStyles?.let { it.light to it.dark }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    Box(modifier) {
        val style = styles?.let { if (colors.dark) it.second else it.first }
        if (style != null && !failed) {
            map(style, START_LAT, START_LON, { shown = true }, { failed = true }, Modifier.fillMaxSize())
        }
        if (!shown || failed) Box(Modifier.fillMaxSize().background(colors.grund).testTag("calm"))
        // Takes the touches: the map stays still and the page scrolls.
        Box(Modifier.fillMaxSize().pointerInput(Unit) {})
    }
}

@Composable
private fun NativeStartMap(
    style: String,
    lat: Double,
    lon: Double,
    shown: () -> Unit,
    failed: () -> Unit,
    modifier: Modifier,
) {
    // With a texture the view can be cut round.
    val native = rememberNativeMap(texture = true, onFailed = failed) ?: return
    val drawn by rememberUpdatedState(shown)
    DisposableEffect(native) {
        val listener = MapView.OnDidFinishRenderingMapListener { fully -> if (fully) drawn() }
        native.view.addOnDidFinishRenderingMapListener(listener)
        native.view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        onDispose { native.view.removeOnDidFinishRenderingMapListener(listener) }
    }
    LaunchedEffect(native.map, style) {
        val map = native.map ?: return@LaunchedEffect
        map.uiSettings.setAllGesturesEnabled(false)
        map.moveCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(LatLng(lat, lon)).zoom(START_ZOOM).build(),
            ),
        )
        map.setStyle(Style.Builder().fromUri(style))
    }
    AndroidView({ native.view }, modifier)
}
