package de.pnientiedt.owncircle.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod

/** Puts a text on the clipboard; secrets are hidden in the preview Android shows. */
private fun Context.copy(text: String, secret: Boolean) {
    val clip = ClipData.newPlainText(getString(R.string.app_name), text)
    if (secret && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

@Composable
fun CircleScreen(model: CircleViewModel, signIn: (SignInMethod) -> Unit = {}) {
    LaunchedEffect(Unit) { model.load() }
    ConfirmDialog(model)
    var email by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("ioBroker") }
    var name by rememberSaveable { mutableStateOf("") }
    val circle = model.circle
    // Leaving the screen ends the one showing of a key; turning the phone does not.
    val context = LocalContext.current
    DisposableEffect(Unit) {
        onDispose { if ((context as? Activity)?.isChangingConfigurations != true) model.dismissKey() }
    }
    ScreenList {
        item { CircleChips(model.circles, circle?.id) { model.act { model.select(it) } } }
        item { Message(model, signIn) }
        model.invitations.forEach { invitation ->
            item("invitation-${invitation.circleId}") {
                Column {
                    Text(stringResource(R.string.invitation, invitation.circleName, invitation.invitedBy))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ model.act { model.accept(invitation.circleId) } }) {
                            Text(stringResource(R.string.accept))
                        }
                        TextButton({ model.act { model.decline(invitation.circleId) } }) {
                            Text(stringResource(R.string.decline))
                        }
                    }
                }
            }
        }
        if (circle != null) {
            item { Title(R.string.members) }
            circle.members.forEach { member -> item("member-${member.personId}") { Text(member.name) } }
            if (model.isOwner) {
                circle.invitations.forEach { address ->
                    item("invited-$address") {
                        Entry(stringResource(R.string.invited, address), R.string.withdraw) {
                            model.act { model.revokeInvitation(address) }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(email, { email = it }, label = { Text(stringResource(R.string.email)) })
                        Text(stringResource(R.string.invite_hint))
                        Button(
                            {
                                model.act { model.invite(email) }
                                email = ""
                            },
                            enabled = email.contains('@') && !model.busy,
                        ) { Text(stringResource(R.string.invite)) }
                    }
                }
            }
            item { HorizontalDivider() }
            item { Title(R.string.adapter_keys) }
            circle.adapterKeys.forEach { key ->
                item("key-${key.keyId}") { Entry(key.label, R.string.revoke) { model.askRevoke(key) } }
            }
            item {
                val secret = model.newKey
                if (secret != null) {
                    NewKey(secret, model.serverUrl, model::dismissKey)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            label,
                            { label = it.take(50) },
                            label = { Text(stringResource(R.string.key_label)) },
                        )
                        Button(
                            { model.act { model.createAdapterKey(label) } },
                            enabled = label.isNotBlank() && !model.busy,
                        ) {
                            Text(stringResource(R.string.create_key))
                        }
                    }
                }
            }
            item { HorizontalDivider() }
            item { TextButton(model::askLeave) { Text(stringResource(R.string.leave_circle)) } }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name,
                    { name = it.take(50) },
                    label = { Text(stringResource(R.string.circle_name)) },
                )
                Button(
                    {
                        model.act { model.createCircle(name) }
                        name = ""
                    },
                    enabled = name.isNotBlank() && !model.busy,
                ) { Text(stringResource(R.string.create_circle)) }
            }
        }
    }
}

@Composable
private fun NewKey(key: String, serverUrl: String, done: () -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.key_once))
        Text(stringResource(R.string.adapter_key))
        Text(key)
        Button({ context.copy(key, secret = true) }, Modifier.testTag("copy-key")) {
            Text(stringResource(R.string.copy))
        }
        Text(stringResource(R.string.server_address))
        Text(serverUrl)
        Button({ context.copy(serverUrl, secret = false) }) { Text(stringResource(R.string.copy)) }
        TextButton(done) { Text(stringResource(R.string.done)) }
    }
}

@Composable
fun Entry(text: String, action: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        TextButton(onClick) { Text(stringResource(action)) }
    }
}
