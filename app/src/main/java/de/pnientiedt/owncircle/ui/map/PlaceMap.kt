package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import kotlin.math.cos
import kotlin.math.ln

/** The map behind a place: its style, the point, and how many metres a dp stands for. */
typealias PlaceMapSlot = @Composable (style: String, lat: Double, lon: Double, metersPerDp: Double, Modifier) -> Unit

/** Metres of one dp at zoom 0 on the equator, with the tiles of 512 MapLibre counts in. */
private const val METERS_AT_ZOOM_0 = 78_271.517

/** A still picture of the surroundings; the circle is drawn over it. */
@Composable
fun NativePlaceMap(style: String, lat: Double, lon: Double, metersPerDp: Double, modifier: Modifier = Modifier) {
    val native = rememberNativeMap(texture = true, onFailed = {}) ?: return
    val map = native.map
    val density = LocalDensity.current.density
    LaunchedEffect(map, style) { map?.setStyle(Style.Builder().fromUri(style)) }
    LaunchedEffect(map, lat, lon, metersPerDp) {
        val ready = map ?: return@LaunchedEffect
        ready.uiSettings.setAllGesturesEnabled(false)
        val zoom = ln(METERS_AT_ZOOM_0 * cos(Math.toRadians(lat)) / metersPerDp) / ln(2.0)
        val position = CameraPosition.Builder()
            .target(LatLng(lat, lon))
            .zoom(zoom)
            // The point 10 above the middle, where the circle is drawn.
            .padding(0.0, 0.0, 0.0, 20.0 * density)
            .build()
        ready.moveCamera(CameraUpdateFactory.newCameraPosition(position))
    }
    Box(modifier.clipToBounds()) {
        AndroidView({ native.view }, Modifier.fillMaxSize())
        Text(
            "© OpenStreetMap, OpenFreeMap",
            // Above the sheet, which covers the lower end of the map.
            Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 32.dp),
            style = OwnType.menue.copy(fontSize = 10.sp),
            color = LocalOwnColors.current.leise,
        )
    }
}
