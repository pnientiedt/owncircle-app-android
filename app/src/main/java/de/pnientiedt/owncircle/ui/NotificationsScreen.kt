package de.pnientiedt.owncircle.ui

import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.push.arrivalsAllowed
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.OwnSwitch
import de.pnientiedt.owncircle.ui.parts.PageHeader
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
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
    PageList(14.dp) {
        item("head") { PageHeader(stringResource(R.string.notifications), back) }
        if (!allowed) {
            item("blocked") {
                Notice(
                    stringResource(R.string.arrivals_blocked),
                    text = stringResource(R.string.open_settings),
                    onClick = { context.openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS) },
                )
            }
        }
        if (model.message != null) item("message") { NoticeMessage(model, signIn) }
        if (settings == null) {
            item("loading") {
                if (model.busy) {
                    Text(stringResource(R.string.loading))
                } else {
                    SideButton(stringResource(R.string.retry)) { model.act { model.load() } }
                }
            }
            return@PageList
        }
        item("enabled") {
            MainSwitch(settings.enabled, !model.busy) { model.act { model.setEnabled(it) } }
        }
        model.people.forEach { person ->
            item("person-${person.id}") {
                val colors = LocalOwnColors.current
                Surface(
                    Modifier.alpha(if (settings.enabled) 1f else 0.55f),
                    shape = MaterialTheme.shapes.large,
                    color = colors.flaeche,
                ) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(18.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PersonRing(person.name, person.color, PersonState.PLACE, person.name, size = 48.dp)
                            Text(
                                stringResource(R.string.arrivals_when, person.name),
                                style = OwnType.abschnitt.copy(fontSize = 19.sp, lineHeight = 25.sp),
                            )
                        }
                        person.places.homeFirst().forEach { place ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(12.dp).background(colors.place(place.color), CircleShape))
                                    Text(place.name, style = OwnType.text.copy(fontWeight = FontWeight.SemiBold))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("arrive" to R.string.arrivals_arrive, "leave" to R.string.arrivals_leave)
                                        .forEach { (on, label) ->
                                            val chosen = settings.enabled &&
                                                settings.muted.none {
                                                    it.personId == person.id && it.placeId == place.id && it.on == on
                                                }
                                            Choice(
                                                stringResource(label),
                                                chosen,
                                                settings.enabled && !model.busy,
                                                Modifier.weight(1f),
                                            ) { model.act { model.toggle(person.id, place.id, on) } }
                                        }
                                }
                            }
                        }
                    }
                }
            }
        }
        item("hint") {
            Text(
                stringResource(R.string.arrivals_hint),
                Modifier.padding(horizontal = 6.dp),
                style = OwnType.text.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = LocalOwnColors.current.leise,
            )
        }
    }
}

/** The switch for all, on a card of its own that toggles as a whole. */
@Composable
private fun MainSwitch(on: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    val colors = LocalOwnColors.current
    Surface(shape = MaterialTheme.shapes.large, color = colors.flaeche) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = change)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            Arrangement.spacedBy(14.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.arrivals_enabled), style = OwnType.eingabe.copy(fontWeight = FontWeight.Bold))
                Text(
                    stringResource(R.string.arrivals_enabled_hint),
                    Modifier.padding(top = 3.dp, bottom = 1.dp),
                    style = OwnType.klein.copy(fontWeight = FontWeight.Normal),
                    color = colors.leise,
                )
            }
            OwnSwitch(on, enabled)
        }
    }
}

/** One report: filled while chosen, else outlined and struck through. */
@Composable
private fun Choice(text: String, chosen: Boolean, enabled: Boolean, modifier: Modifier, toggle: () -> Unit) {
    val colors = LocalOwnColors.current
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(if (chosen) colors.aktion else colors.flaeche)
            .border(BorderStroke(1.5.dp, if (chosen) colors.aktion else colors.feldRand), CircleShape)
            .selectable(chosen, enabled = enabled, role = Role.Checkbox, onClick = toggle),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = OwnType.text.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            color = if (chosen) colors.aufAktion else colors.leise,
            textDecoration = if (chosen) null else TextDecoration.LineThrough,
            textAlign = TextAlign.Center,
        )
    }
}
