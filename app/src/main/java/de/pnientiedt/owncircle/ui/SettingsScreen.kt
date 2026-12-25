package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod

/** Devices, deleting one's data, the own name and the diagnostics. */
@Composable
fun SettingsScreen(model: SettingsViewModel, ownKeyId: String?, signIn: (SignInMethod) -> Unit = {}) {
    LaunchedEffect(Unit) { model.load() }
    ConfirmDialog(model)
    val events = rememberEvents()
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    val name = typed ?: model.name.orEmpty()
    ScreenList {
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
                    enabled = cleanName(name).let { it != null && it != model.name } && !model.busy,
                ) { Text(stringResource(R.string.save)) }
            }
        }
        item { HorizontalDivider() }
        item { Text(stringResource(R.string.installed_version, BuildConfig.VERSION_NAME)) }
        item { HorizontalDivider() }
        diagnostics(events)
    }
}
