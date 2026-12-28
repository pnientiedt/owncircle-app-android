package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.DangerButton
import de.pnientiedt.owncircle.ui.parts.LanguageSwitch
import de.pnientiedt.owncircle.ui.parts.LeadRow
import de.pnientiedt.owncircle.ui.parts.SwitchRow
import de.pnientiedt.owncircle.ui.parts.TextAction
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

/** "Me" and the pages below it. */
enum class MePage { HOME, NAME, DEVICES, VERSION, DIAGNOSTICS, STATISTICS }

/** Above this scale of the text, what stands beside a title goes below it. */
const val LARGE_TEXT = 1.3f

/**
 * The page of one's own person: sharing, where one is, and the settings. [version] says what is known
 * about updates, if anything.
 */
@Composable
fun MeScreen(
    status: StatusViewModel,
    settings: SettingsViewModel,
    color: Int,
    ownKeyId: String?,
    version: Int?,
    open: (MePage) -> Unit,
    statusSignIn: (SignInMethod) -> Unit = {},
    signIn: (SignInMethod) -> Unit = {},
) {
    val now = rememberStatus(status)
    ConfirmDialog(settings)
    val name = settings.name ?: stringResource(R.string.tab_me)
    BoxWithConstraints {
        // Where the bars of the system take room the design does not show, the page moves closer
        // together, so that its last line is not cut off.
        val close = maxHeight < DESIGN_HEIGHT
        PageList(if (close) 6.dp else 10.dp, if (close) 4.dp else 14.dp, if (close) 4.dp else 20.dp) {
            item("head") {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = OwnType.titel)
                    TextAction(stringResource(R.string.change_name), R.drawable.ic_edit) { open(MePage.NAME) }
                }
            }
            if (settings.message != null) item("message") { NoticeMessage(settings, signIn) }
            statusItems(status, now, name, color, statusSignIn)
            item("settings") { Settings(settings, ownKeyId, version, open) }
            item("end") { End(settings, open) }
        }
    }
}

/** The height the page has in the design. */
private val DESIGN_HEIGHT = 760.dp

/** Diagnostics and deleting at the end: beside each other, with large text one below the other. */
@Composable
private fun End(settings: SettingsViewModel, open: (MePage) -> Unit) {
    val diagnostics: @Composable (Modifier) -> Unit = { modifier ->
        TextButton(
            { open(MePage.DIAGNOSTICS) },
            modifier.heightIn(min = 48.dp),
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = LocalOwnColors.current.text),
        ) { Text(stringResource(R.string.diagnostics), style = OwnType.knopf) }
    }
    // Words only, without room around them: each takes its half of the line.
    val delete: @Composable (Modifier) -> Unit = { modifier ->
        DangerButton(
            stringResource(R.string.delete_data),
            modifier,
            enabled = !settings.busy,
            padding = PaddingValues(0.dp),
            onClick = settings::askDeleteData,
        )
    }
    if (LocalDensity.current.fontScale > LARGE_TEXT) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            diagnostics(Modifier.fillMaxWidth())
            delete(Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            diagnostics(Modifier.weight(1f))
            delete(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Symbol(icon: Int) = Icon(painterResource(icon), null, Modifier.size(24.dp))

@Composable
private fun Chevron() =
    Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(18.dp), tint = LocalOwnColors.current.leise)

/** A row that leads to a page. */
@Composable
private fun PageRow(title: String, icon: Int, detail: String?, onClick: () -> Unit) =
    LeadRow(title, detail = detail, leading = { Symbol(icon) }, trailing = { Chevron() }, onClick = onClick, space = 0.dp)

@Composable
private fun Settings(settings: SettingsViewModel, ownKeyId: String?, version: Int?, open: (MePage) -> Unit) {
    Card {
        settings.consent?.let { granted ->
            SwitchRow(
                stringResource(R.string.consent_switch),
                stringResource(R.string.consent_switch_hint),
                granted,
                enabled = !settings.busy,
                leading = { Symbol(R.drawable.ic_clock) },
            ) { settings.act { settings.setConsent(it) } }
            CardLine()
        }
        val devices = settings.devices
        PageRow(
            stringResource(R.string.devices),
            R.drawable.ic_phone,
            when {
                devices.isEmpty() -> null
                devices.size == 1 && devices.single().keyId == ownKeyId -> stringResource(R.string.this_phone)
                else -> pluralStringResource(R.plurals.device_count, devices.size, devices.size)
            },
        ) { open(MePage.DEVICES) }
        CardLine()
        Language()
        CardLine()
        if (settings.admin) {
            PageRow(stringResource(R.string.usage), R.drawable.ic_bars, stringResource(R.string.usage_detail)) {
                open(MePage.STATISTICS)
            }
            CardLine()
        }
        PageRow(
            stringResource(R.string.installed_version, BuildConfig.VERSION_NAME),
            R.drawable.ic_calendar,
            version?.let { stringResource(it) },
        ) { open(MePage.VERSION) }
    }
}

@Composable
private fun Language() {
    val language = LocalLanguage.current
    val title = stringResource(R.string.language)
    val below = LocalDensity.current.fontScale > LARGE_TEXT
    Column {
        LeadRow(
            title,
            leading = { Symbol(R.drawable.ic_map) },
            trailing = if (below) null else ({ LanguageSwitch(language.current, language.choose) }),
            space = 0.dp,
        )
        if (below) LanguageSwitch(language.current, language.choose, Modifier.padding(start = 38.dp, bottom = 8.dp))
    }
}
