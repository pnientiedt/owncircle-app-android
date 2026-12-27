package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.LeadRow
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.PageHeader
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import de.pnientiedt.owncircle.update.Search

// The pages below "Me".

/** The own name; [back] also once it is saved. */
@Composable
fun NameScreen(model: SettingsViewModel, back: () -> Unit, signIn: (SignInMethod) -> Unit = {}) {
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    val name = typed ?: model.name.orEmpty()
    // Saving goes on if the page is left meanwhile; [back] would then close whatever came after it.
    var shown by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        shown = true
        onDispose { shown = false }
    }
    PageList(12.dp) {
        item("head") { PageHeader(stringResource(R.string.change_name), back = back) }
        if (model.message != null) item("message") { NoticeMessage(model, signIn) }
        item("name") { NameField(name) { typed = it } }
        item("hints") {
            Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp)) {
                val color = LocalOwnColors.current.leise
                Text(stringResource(R.string.name_visible), style = OwnType.klein, color = color)
                Text(stringResource(R.string.name_iobroker_hint), style = OwnType.klein, color = color)
            }
        }
        item("save") {
            MainButton(
                stringResource(R.string.save),
                // A name that was never chosen can be confirmed as it is.
                enabled = cleanName(name).let { it != null && (it != model.name || model.nameChosen == false) } &&
                    !model.busy,
            ) {
                model.act {
                    if (model.rename(name)) {
                        typed = null
                        if (shown) back()
                    }
                }
            }
        }
    }
}

/** The devices signed in, each of which can be revoked. */
@Composable
fun DevicesScreen(model: SettingsViewModel, ownKeyId: String?, back: () -> Unit, signIn: (SignInMethod) -> Unit = {}) {
    ConfirmDialog(model)
    PageList(12.dp) {
        item("head") { PageHeader(stringResource(R.string.devices), back = back) }
        if (model.message != null) item("message") { NoticeMessage(model, signIn) }
        if (model.devices.isEmpty()) return@PageList
        item("devices") {
            Card {
                model.devices.forEachIndexed { index, device ->
                    if (index > 0) CardLine()
                    LeadRow(
                        if (device.keyId == ownKeyId) {
                            stringResource(R.string.this_device, device.label)
                        } else {
                            device.label
                        },
                        leading = { Icon(painterResource(R.drawable.ic_phone), null, Modifier.size(24.dp)) },
                        trailing = {
                            TextButton(
                                { model.askRevoke(device) },
                                Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = LocalOwnColors.current.gefahr),
                            ) { Text(stringResource(R.string.revoke), style = OwnType.knopf) }
                        },
                    )
                }
            }
        }
    }
}

/**
 * The installed version and the search for a newer one. Without [searchUpdates] the build takes no
 * updates and there is nothing to search.
 */
@Composable
fun VersionScreen(search: Search?, searchUpdates: (() -> Unit)?, back: () -> Unit) {
    PageList(12.dp) {
        item("head") { PageHeader(stringResource(R.string.tab_version), back = back) }
        item("version") {
            Card {
                LeadRow(
                    stringResource(R.string.installed_version, BuildConfig.VERSION_NAME),
                    detail = search?.let { stringResource(it.text) },
                    leading = { Icon(painterResource(R.drawable.ic_calendar), null, Modifier.size(24.dp)) },
                )
            }
        }
        if (searchUpdates != null) {
            item("search") {
                MainButton(
                    stringResource(R.string.search_updates),
                    enabled = search != Search.RUNNING,
                    onClick = searchUpdates,
                )
            }
        }
    }
}

/** What a search has to say. */
val Search.text: Int
    get() = when (this) {
        Search.RUNNING -> R.string.search_running
        Search.FOUND -> R.string.search_found
        Search.CURRENT -> R.string.search_current
        Search.FAILED -> R.string.search_failed
    }
