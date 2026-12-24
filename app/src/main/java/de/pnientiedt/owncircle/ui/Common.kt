package de.pnientiedt.owncircle.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.Session
import kotlinx.coroutines.delay

/** Counts the seconds while the screen is visible, to look again at what changes elsewhere. */
@Composable
fun rememberTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                tick++
                delay(1_000)
            }
        }
    }
    return tick
}

@Composable
fun ScreenList(content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier
        .fillMaxSize()
        .padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    content = content,
)

@Composable
fun Title(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.titleLarge)

@Composable
fun Message(model: ScreenModel) {
    model.message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
}

fun Context.openSettings(action: String) {
    val intent = Intent(action)
    if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    runCatching { startActivity(intent) }
}

/** Asks for permissions; if Android no longer shows the question, the next tap opens the app settings. */
@Composable
fun PermissionButton(
    permissions: List<String>,
    modifier: Modifier = Modifier,
    label: Int = R.string.allow,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    var refused by remember(permissions) { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        refused = result.values.none { it }
    }
    Button(
        modifier = modifier,
        enabled = enabled,
        onClick = {
            if (refused) {
                val app = Uri.fromParts("package", context.packageName, null)
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
            } else {
                launcher.launch(permissions.toTypedArray())
            }
        },
    ) { Text(stringResource(label)) }
}

/** Starts the sign in; [then] runs once it has succeeded. */
@Composable
fun rememberSignIn(session: Session, model: ScreenModel, then: suspend () -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        model.act { model.attempt { if (session.completeSignIn(result.data)) then() } }
    }
    return { model.act { model.attempt { launcher.launch(session.signInIntent()) } } }
}
