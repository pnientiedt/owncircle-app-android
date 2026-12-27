package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.update.Search

/**
 * Devices, deleting one's data, the own name, the version and the diagnostics. Without
 * [searchUpdates] the build takes no updates and there is nothing to search.
 */
@Composable
fun SettingsScreen(
    model: SettingsViewModel,
    ownKeyId: String?,
    search: Search? = null,
    searchUpdates: (() -> Unit)? = null,
    signIn: (SignInMethod) -> Unit = {},
) {
    val items = rememberSettingsItems(model, ownKeyId, search, searchUpdates, signIn)
    ScreenList(items)
}

@Composable
fun rememberSettingsItems(
    model: SettingsViewModel,
    ownKeyId: String?,
    search: Search?,
    searchUpdates: (() -> Unit)?,
    signIn: (SignInMethod) -> Unit,
): LazyListScope.() -> Unit {
    LaunchedEffect(Unit) { model.load() }
    ConfirmDialog(model)
    val events = rememberEvents()
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    val name = typed ?: model.name.orEmpty()
    return {
        item { Message(model, signIn) }
        item { Title(R.string.devices) }
        model.devices.forEach { device ->
            item("device-${device.keyId}") {
                val label = if (device.keyId == ownKeyId) {
                    stringResource(R.string.this_device, device.label)
                } else {
                    device.label
                }
                Entry(label, R.string.revoke) { model.askRevoke(device) }
            }
        }
        item { HorizontalDivider() }
        item {
            TextButton(model::askDeleteData, enabled = !model.busy) { Text(stringResource(R.string.delete_data)) }
        }
        item { HorizontalDivider() }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NameField(name) { typed = it }
                Text(stringResource(R.string.name_visible))
                Text(stringResource(R.string.name_iobroker_hint))
                Button(
                    { model.act { if (model.rename(name)) typed = null } },
                    // A name that was never chosen can be confirmed as it is.
                    enabled = cleanName(name).let { it != null && (it != model.name || model.nameChosen == false) } &&
                        !model.busy,
                ) { Text(stringResource(R.string.save)) }
            }
        }
        item { HorizontalDivider() }
        item { Version(search, searchUpdates) }
        item { HorizontalDivider() }
        diagnostics(events)
    }
}

@Composable
private fun Version(search: Search?, searchUpdates: (() -> Unit)?) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.installed_version, BuildConfig.VERSION_NAME), Modifier.weight(1f))
            if (searchUpdates != null) {
                TextButton(searchUpdates, enabled = search != Search.RUNNING) {
                    Text(stringResource(R.string.search_updates))
                }
            }
        }
        if (search != null) {
            val result = when (search) {
                Search.RUNNING -> R.string.search_running
                Search.FOUND -> R.string.search_found
                Search.CURRENT -> R.string.search_current
                Search.FAILED -> R.string.search_failed
            }
            Text(stringResource(result), Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Entry(text: String, action: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        TextButton(onClick) { Text(stringResource(action)) }
    }
}
