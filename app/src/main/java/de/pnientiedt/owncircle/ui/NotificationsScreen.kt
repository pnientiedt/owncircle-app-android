package de.pnientiedt.owncircle.ui

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.push.arrivalsAllowed
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.parts.SwitchRow
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

/** What one is told about: per person and place, arrival and departure apart. */
@Composable
fun NotificationsScreen(model: NotificationsViewModel, back: () -> Unit, signIn: (SignInMethod) -> Unit = {}) {
    LaunchedEffect(model) { model.load() }
    val context = LocalContext.current
    // The setting of Android may have been changed meanwhile.
    val tick = rememberTick()
    val allowed = remember(tick) { arrivalsAllowed(context) }
    val settings = model.settings
    ScreenList {
        item("head") {
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(back, Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                }
                Text(stringResource(R.string.notifications), style = OwnType.abschnitt)
            }
        }
        if (!allowed) {
            item("blocked") {
                Notice(
                    stringResource(R.string.arrivals_blocked),
                    text = stringResource(R.string.open_settings),
                    onClick = { context.openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS) },
                )
            }
        }
        if (model.message != null) item("message") { Message(model, signIn) }
        if (settings == null) {
            item("loading") {
                if (model.busy) {
                    Text(stringResource(R.string.loading))
                } else {
                    SideButton(stringResource(R.string.retry)) { model.act { model.load() } }
                }
            }
            return@ScreenList
        }
        item("enabled") {
            SwitchRow(
                stringResource(R.string.arrivals_enabled),
                stringResource(R.string.arrivals_enabled_hint),
                settings.enabled,
                enabled = !model.busy,
            ) { model.act { model.setEnabled(it) } }
        }
        model.people.forEach { person ->
            item("person-${person.id}") {
                Surface(shape = MaterialTheme.shapes.large, color = LocalOwnColors.current.flaeche) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            PersonRing(person.name, person.color, PersonState.PLACE, person.name, size = 40.dp)
                            Text(stringResource(R.string.arrivals_when, person.name), style = OwnType.zeile)
                        }
                        person.places.forEach { place ->
                            Text(place.name, style = OwnType.klein)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("arrive" to R.string.arrivals_arrive, "leave" to R.string.arrivals_leave)
                                    .forEach { (on, label) ->
                                        val chosen = settings.enabled &&
                                            settings.muted.none {
                                                it.personId == person.id && it.placeId == place.id && it.on == on
                                            }
                                        FilterChip(
                                            chosen,
                                            { model.act { model.toggle(person.id, place.id, on) } },
                                            {
                                                Text(
                                                    stringResource(label),
                                                    textDecoration = if (chosen) null else TextDecoration.LineThrough,
                                                )
                                            },
                                            Modifier.heightIn(min = 48.dp),
                                            enabled = settings.enabled && !model.busy,
                                        )
                                    }
                            }
                        }
                    }
                }
            }
        }
        item("hint") {
            Text(stringResource(R.string.arrivals_hint), style = OwnType.klein, color = LocalOwnColors.current.leise)
        }
    }
}
