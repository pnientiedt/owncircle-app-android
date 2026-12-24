package de.pnientiedt.owncircle.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.service.CountingReportSink
import de.pnientiedt.owncircle.service.DebugPlaces
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.service.LocationSource
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.service.TrackingService
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun Context.granted(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** Grant the permissions and switch sharing on and off; debug builds add the tools for the device test. */
@Composable
fun StartScreen() {
    val context = LocalContext.current
    val store = remember { StateStore(context) }
    var tick by remember { mutableIntStateOf(0) }

    // Permissions and state change outside of this screen, so it looks again while it is visible.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                tick++
                delay(1_000)
            }
        }
    }

    val state = remember(tick) { store.load() }
    val fine = remember(tick) { context.granted(Manifest.permission.ACCESS_FINE_LOCATION) }
    val background = remember(tick) { context.granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
    val activity = remember(tick) { context.granted(Manifest.permission.ACTIVITY_RECOGNITION) }
    val ready = fine && background

    // Sharing that is on but lost its service (force stop) comes back when the app is opened.
    // The service also has to hear of a new permission to register motion detection again.
    LaunchedEffect(ready, activity) { if (ready && store.load().sharing) TrackingService.start(context) }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text(stringResource(R.string.permissions), style = MaterialTheme.typography.titleLarge) }
        item {
            PermissionRow(
                R.string.permission_location, fine, tick,
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            )
        }
        // Android only offers "all the time" after the location itself was granted.
        item {
            PermissionRow(
                R.string.permission_background, background, tick,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION, enabled = fine,
            )
        }
        item {
            PermissionRow(
                R.string.permission_activity, activity, tick,
                Manifest.permission.ACTIVITY_RECOGNITION,
            )
        }
        // Notifications exist as a permission since Android 13.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            item {
                PermissionRow(
                    R.string.permission_notifications,
                    context.granted(Manifest.permission.POST_NOTIFICATIONS), tick,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            }
        }
        item { HorizontalDivider() }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.share_location), Modifier.weight(1f))
                Switch(
                    checked = state.sharing,
                    enabled = ready || state.sharing,
                    onCheckedChange = { if (it) TrackingService.start(context) else TrackingService.stop(context) },
                )
            }
        }
        if (BuildConfig.DEBUG) debugSection(context, tick)
    }
}

/** Asks for a permission; if Android no longer shows the question, the second tap opens the app settings. */
@Composable
private fun PermissionRow(
    label: Int,
    granted: Boolean,
    tick: Int,
    vararg permissions: String,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        refused = result.values.none { it }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        if (granted) {
            Text(stringResource(R.string.granted))
        } else {
            Button(
                enabled = enabled,
                onClick = {
                    if (refused) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    } else {
                        launcher.launch(arrayOf(*permissions))
                    }
                },
            ) { Text(stringResource(R.string.allow)) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.debugSection(context: Context, tick: Int) {
    item { HorizontalDivider() }
    item { Text(stringResource(R.string.debug_section), style = MaterialTheme.typography.titleLarge) }
    item {
        val state = remember(tick) { StateStore(context).load() }
        val reports = remember(tick) { CountingReportSink(context).count() }
        Text(stringResource(R.string.debug_status, state.places.size, state.placeIds.size, reports))
    }
    item {
        var message by remember { mutableStateOf<String?>(null) }
        Button(onClick = { addConnectedWifi(context) { message = it } }) {
            Text(stringResource(R.string.debug_add_wifi))
        }
        message?.let { Text(it) }
    }
    item { Text(stringResource(R.string.debug_events), style = MaterialTheme.typography.titleMedium) }
    items(EventLog(context).entries()) { entry ->
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(entry.at))
        Text("$time  ${entry.text}", style = MaterialTheme.typography.bodySmall)
    }
}

private fun addConnectedWifi(context: Context, done: (String) -> Unit) {
    val wifi = StateStore(context).load().wifi ?: return done(context.getString(R.string.debug_no_wifi))
    LocationSource.current(context) { fix ->
        if (fix == null) {
            done(context.getString(R.string.debug_no_position))
        } else {
            val places = StateStore(context).load().places
            TrackingService.setPlaces(context, DebugPlaces.withWifiPlace(places, wifi, fix.position))
            done(context.getString(R.string.debug_added, fix.accuracy.toInt()))
        }
    }
}
