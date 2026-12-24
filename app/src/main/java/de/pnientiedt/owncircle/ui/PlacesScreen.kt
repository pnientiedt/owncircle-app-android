package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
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
                    Text(place.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                            stringResource(R.string.home).takeIf { place.home },
                            stringResource(R.string.radius, place.radius.roundToInt()),
                            place.wifis.joinToString { it.ssid }.ifEmpty { null },
                        ).joinToString(" · "),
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
        OutlinedTextField(
            draft.name,
            { model.draft = draft.copy(name = it.take(50)) },
            label = { Text(stringResource(R.string.place_name)) },
        )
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
