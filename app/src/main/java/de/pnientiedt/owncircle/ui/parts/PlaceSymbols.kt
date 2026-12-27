package de.pnientiedt.owncircle.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

val PlaceIcon.drawable: Int
    get() = when (this) {
        PlaceIcon.PIN -> R.drawable.ic_place_pin
        PlaceIcon.HOME -> R.drawable.ic_place_home
        PlaceIcon.WORK -> R.drawable.ic_place_work
        PlaceIcon.SCHOOL -> R.drawable.ic_place_school
        PlaceIcon.KITA -> R.drawable.ic_place_kita
        PlaceIcon.FAMILY -> R.drawable.ic_place_family
        PlaceIcon.SHOPPING -> R.drawable.ic_place_shopping
        PlaceIcon.SPORT -> R.drawable.ic_place_sport
        PlaceIcon.DOCTOR -> R.drawable.ic_place_doctor
        PlaceIcon.RESTAURANT -> R.drawable.ic_place_restaurant
        PlaceIcon.CAFE -> R.drawable.ic_place_cafe
        PlaceIcon.GARDEN -> R.drawable.ic_place_garden
        PlaceIcon.STATION -> R.drawable.ic_place_station
        PlaceIcon.CAR -> R.drawable.ic_place_car
        PlaceIcon.MUSIC -> R.drawable.ic_place_music
        PlaceIcon.HEART -> R.drawable.ic_place_heart
    }

/** The name of the symbol, shown in the choice and read aloud. */
val PlaceIcon.title: Int
    get() = when (this) {
        PlaceIcon.PIN -> R.string.place_icon_pin
        PlaceIcon.HOME -> R.string.place_icon_home
        PlaceIcon.WORK -> R.string.place_icon_work
        PlaceIcon.SCHOOL -> R.string.place_icon_school
        PlaceIcon.KITA -> R.string.place_icon_kita
        PlaceIcon.FAMILY -> R.string.place_icon_family
        PlaceIcon.SHOPPING -> R.string.place_icon_shopping
        PlaceIcon.SPORT -> R.string.place_icon_sport
        PlaceIcon.DOCTOR -> R.string.place_icon_doctor
        PlaceIcon.RESTAURANT -> R.string.place_icon_restaurant
        PlaceIcon.CAFE -> R.string.place_icon_cafe
        PlaceIcon.GARDEN -> R.string.place_icon_garden
        PlaceIcon.STATION -> R.string.place_icon_station
        PlaceIcon.CAR -> R.string.place_icon_car
        PlaceIcon.MUSIC -> R.string.place_icon_music
        PlaceIcon.HEART -> R.string.place_icon_heart
    }

/** The round button beside the name of a place, in the colour of the place. */
@Composable
fun SymbolButton(icon: PlaceIcon, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalOwnColors.current
    val label = stringResource(R.string.symbol_button, stringResource(icon.title))
    Column(modifier, Arrangement.spacedBy(5.dp)) {
        Text(stringResource(R.string.symbol), style = OwnType.klein.copy(fontWeight = FontWeight.SemiBold), color = colors.leise)
        Box(
            Modifier
                .size(48.dp)
                .background(color, CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon.drawable), null, Modifier.size(22.dp), tint = colors.aufPerson)
        }
    }
}

/** The sheet with all symbols, four in a row, two with large text. A tap chooses and closes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SymbolSheet(chosen: PlaceIcon, color: Color, choose: (PlaceIcon) -> Unit, close: () -> Unit) {
    val colors = LocalOwnColors.current
    // Four names of double size side by side would break in the middle of the words.
    val columns = if (LocalDensity.current.fontScale > 1.3f) 2 else 4
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.flaeche,
        contentColor = colors.text,
        scrimColor = Color(0x7313202B),
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 16.dp).size(40.dp, 4.dp).background(colors.griff, CircleShape))
        },
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        ) {
            Text(stringResource(R.string.choose_symbol), Modifier.padding(bottom = 18.dp), style = OwnType.titel.copy(fontSize = 24.sp))
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(18.dp)) {
                PlaceIcon.entries.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        row.forEach { icon ->
                            val here = icon == chosen
                            Column(
                                Modifier.weight(1f).selectable(here, role = Role.RadioButton) {
                                    choose(icon)
                                    close()
                                },
                                Arrangement.spacedBy(6.dp),
                                Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier.size(56.dp).background(if (here) color else colors.grund, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(icon.drawable), null, Modifier.size(24.dp),
                                        tint = if (here) colors.aufPerson else colors.text,
                                    )
                                }
                                Text(
                                    stringResource(icon.title),
                                    style = OwnType.klein.copy(fontWeight = FontWeight.SemiBold),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
