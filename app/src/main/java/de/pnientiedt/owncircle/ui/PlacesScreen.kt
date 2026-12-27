package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.ui.parts.Field
import de.pnientiedt.owncircle.ui.parts.IconRow
import de.pnientiedt.owncircle.ui.parts.SymbolButton
import de.pnientiedt.owncircle.ui.parts.SymbolSheet
import de.pnientiedt.owncircle.ui.parts.drawable
import de.pnientiedt.owncircle.ui.parts.title
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import kotlin.math.roundToInt

@Composable
fun PlacesScreen(model: PlacesViewModel, signIn: (SignInMethod) -> Unit = {}) {
    LaunchedEffect(Unit) { model.load() }
    ConfirmDialog(model)
    ScreenList {
        item { CircleChips(model.circles, model.selected) { model.act { model.select(it) } } }
        item { Message(model, signIn) }
        item {
            val draft = model.draft
            if (draft != null) {
                Editor(model, draft)
            } else {
                Button({ model.act { model.startNewPlace() } }, enabled = model.selected != null && !model.busy) {
                    Text(stringResource(R.string.new_place))
                }
            }
        }
        model.places.forEach { place ->
            item(place.id) {
                Column {
                    HorizontalDivider()
                    val symbol = PlaceIcon.of(place.icon, place.home)
                    IconRow(
                        place.name,
                        symbol.drawable,
                        LocalOwnColors.current.place(place.color),
                        detail = listOfNotNull(
                            stringResource(R.string.home).takeIf { place.home },
                            stringResource(R.string.radius, place.radius.roundToInt()),
                            place.wifis.joinToString { it.ssid }.ifEmpty { null },
                        ).joinToString(" · "),
                        iconLabel = stringResource(symbol.title),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton({ model.edit(place) }) { Text(stringResource(R.string.edit)) }
                        if (!place.home) {
                            TextButton({ model.act { model.makeHome(place) } }) {
                                Text(stringResource(R.string.make_home))
                            }
                        }
                        TextButton({ model.askDelete(place) }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Editor(model: PlacesViewModel, draft: Draft) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var choosing by rememberSaveable(draft.id) { mutableStateOf(false) }
        val color = LocalOwnColors.current.place(model.colorOf(draft))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            SymbolButton(draft.symbol, color) { choosing = true }
            Field(
                stringResource(R.string.place_name),
                draft.name,
                { model.draft = draft.copy(name = it.take(50)) },
                Modifier.weight(1f),
            )
        }
        if (choosing) {
            // The draft of the moment of the tap, not of when the sheet opened
            SymbolSheet(draft.symbol, color, { model.draft = model.draft?.copy(picked = it) }) { choosing = false }
        }
        Text(stringResource(R.string.radius, draft.radius.roundToInt()))
        Slider(
            draft.radius.toFloat(),
            { model.draft = draft.copy(radius = (it / 50).roundToInt() * 50.0) },
            valueRange = PlacesViewModel.MIN_RADIUS.toFloat()..PlacesViewModel.MAX_RADIUS.toFloat(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(draft.home, { model.draft = draft.copy(home = it) })
            Text(stringResource(R.string.home))
        }
        draft.wifi?.let { wifi ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(draft.useWifi, { model.draft = draft.copy(useWifi = it) })
                Text(stringResource(R.string.use_wifi, wifi.ssid))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ model.act { model.save() } }, enabled = draft.name.isNotBlank() && !model.busy) {
                Text(stringResource(R.string.save))
            }
            TextButton({ model.draft = null }) { Text(stringResource(R.string.cancel)) }
        }
    }
}
