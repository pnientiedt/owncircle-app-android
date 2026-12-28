package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.ui.map.MAP_SOURCE
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.ui.map.NativePlaceMap
import de.pnientiedt.owncircle.ui.map.PlaceMapSlot
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.Field
import de.pnientiedt.owncircle.ui.parts.OwnSwitch
import de.pnientiedt.owncircle.ui.parts.RoundButton
import de.pnientiedt.owncircle.ui.parts.SymbolButton
import de.pnientiedt.owncircle.ui.parts.SymbolSheet
import de.pnientiedt.owncircle.ui.parts.drawable
import de.pnientiedt.owncircle.ui.parts.title
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import kotlin.math.roundToInt

/** Where the sheet starts and how high the map behind it is. */
private val SHEET_TOP = 372.dp
private val MAP_HEIGHT = 400.dp

/** The place is this far from the top of the map. */
private val CENTRE = 190.dp

/** The circle grows with the radius up to this size; a larger one zooms the map out instead. */
private const val LARGEST = 150.0

private val THUMB = 16.dp

/** How many metres one dp of the map stands for. */
fun metersPerDp(radius: Double): Double = maxOf(1.0, radius / LARGEST)

/** A place being made or edited: the map with its circle, and the sheet with everything about it. */
@Composable
fun PlaceScreen(
    model: PlacesViewModel,
    style: String?,
    signIn: (SignInMethod) -> Unit = {},
    map: PlaceMapSlot = { chosen, lat, lon, scale, modifier -> NativePlaceMap(chosen, lat, lon, scale, modifier) },
) {
    ConfirmDialog(model)
    val draft = model.draft ?: return
    BackHandler(onBack = model::close)
    val colors = LocalOwnColors.current
    val color = colors.place(model.colorOf(draft))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Box(Modifier.fillMaxWidth().height(MAP_HEIGHT)) {
            if (style != null) map(style, draft.lat, draft.lon, metersPerDp(draft.radius), Modifier.fillMaxSize())
            Circle(draft, color, source = style != null)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(SHEET_TOP))
            Surface(
                Modifier.fillMaxWidth().heightIn(min = screen - SHEET_TOP),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = colors.flaeche,
            ) {
                Column(
                    Modifier
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                        )
                        .padding(20.dp),
                    // The buttons stand at the bottom of the screen.
                    Arrangement.SpaceBetween,
                ) {
                    Settings(model, draft, color, signIn)
                    Buttons(model, draft)
                }
            }
        }
        // Over the map, drawn 44 wide as designed.
        RoundButton(
            R.drawable.ic_back,
            stringResource(R.string.back),
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 14.dp, top = 18.dp),
            size = 44.dp,
            floating = true,
            onClick = model::close,
        )
    }
}

/** The circle of the place with its symbol in the middle and the radius below. */
@Composable
private fun Circle(draft: Draft, color: Color, source: Boolean) {
    val colors = LocalOwnColors.current
    val radius = (draft.radius / metersPerDp(draft.radius)).toFloat().dp
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val centre = Offset(size.width / 2, CENTRE.toPx())
            drawCircle(color.copy(alpha = 0.14f), radius.toPx(), centre)
            drawCircle(color, radius.toPx(), centre, style = Stroke(3.dp.toPx()))
        }
        val symbol = stringResource(draft.symbol.title)
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = CENTRE - 22.dp)
                .size(44.dp)
                .background(color, CircleShape)
                .border(3.dp, colors.flaeche, CircleShape)
                .semantics { contentDescription = symbol },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(draft.symbol.drawable), null, Modifier.size(22.dp), tint = colors.aufPerson)
        }
        Captions(radius, draft.radius.roundToInt(), source)
    }
}

/** The radius below the circle and the source of the map, which the radius never covers. */
@Composable
private fun Captions(radius: Dp, meters: Int, source: Boolean) {
    val colors = LocalOwnColors.current
    Layout(
        {
            Surface(Modifier.widthIn(min = 80.dp).testTag("placeRadius"), shape = CircleShape, color = colors.flaeche) {
                Text(
                    stringResource(R.string.meters, meters),
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = OwnType.klein.copy(fontWeight = FontWeight.SemiBold),
                    textAlign = TextAlign.Center,
                )
            }
            if (source) {
                Text(
                    MAP_SOURCE,
                    Modifier.testTag("attribution"),
                    style = OwnType.menue.copy(fontSize = 10.sp),
                    color = colors.leise,
                )
            }
        },
        Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val label = measurables[0].measure(loose)
        val start = 8.dp.roundToPx()
        val from = measurables.getOrNull(1)?.measure(loose.copy(maxWidth = constraints.maxWidth - 2 * start))
        // Both end above the sheet; the radius gives way to the source.
        val sourceTop = (SHEET_TOP - 4.dp).roundToPx() - (from?.height ?: 0)
        val top = minOf((CENTRE + radius + 8.dp).roundToPx(), sourceTop - 2.dp.roundToPx() - label.height)
        layout(constraints.maxWidth, constraints.maxHeight) {
            label.place((constraints.maxWidth - label.width) / 2, top)
            from?.place(start, sourceTop)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Settings(model: PlacesViewModel, draft: Draft, color: Color, signIn: (SignInMethod) -> Unit) {
    val colors = LocalOwnColors.current
    val small = OwnType.klein.copy(fontWeight = FontWeight.SemiBold)
    var choosing by rememberSaveable(draft.id) { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(14.dp)) {
        Text(
            stringResource(if (model.isNew(draft)) R.string.new_place else R.string.place_edit),
            style = OwnType.titel.copy(fontSize = 24.sp),
        )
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
        Column {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(stringResource(R.string.radius_label), style = small, color = colors.leise)
                Text(stringResource(R.string.meters, draft.radius.roundToInt()), style = small)
            }
            Slider(
                draft.radius.toFloat(),
                { model.draft = draft.copy(radius = (it / 50).roundToInt() * 50.0) },
                Modifier.fillMaxWidth().height(42.5.dp),
                valueRange = PlacesViewModel.MIN_RADIUS.toFloat()..PlacesViewModel.MAX_RADIUS.toFloat(),
                thumb = { Box(Modifier.size(THUMB).background(color, CircleShape)) },
                track = { state ->
                    val range = state.valueRange
                    val share = (state.value - range.start) / (range.endInclusive - range.start)
                    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                        // The slider keeps half a thumb free at both ends; the track is drawn to the edges.
                        val end = THUMB.toPx() / 2
                        val corner = CornerRadius(size.height / 2)
                        val start = Offset(-end, 0f)
                        val whole = Size(size.width + 2 * end, size.height)
                        drawRoundRect(colors.grund, start, whole, corner)
                        drawRoundRect(colors.feldRand, start, whole, corner, Stroke(1.dp.toPx()))
                        drawRoundRect(color, start, Size(end + size.width * share, size.height), corner)
                    }
                },
            )
        }
        Column {
            Networks(model, draft)
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(draft.home, role = Role.Switch) { model.draft = draft.copy(home = it) }
                    .heightIn(min = 60.dp),
                Arrangement.spacedBy(14.dp),
                Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.home_switch), style = OwnType.text.copy(fontWeight = FontWeight.SemiBold))
                    Text(
                        stringResource(R.string.home_switch_hint),
                        Modifier.padding(top = 2.dp),
                        style = OwnType.klein.copy(fontWeight = FontWeight.Normal),
                        color = colors.leise,
                    )
                }
                OwnSwitch(draft.home)
            }
        }
        NoticeMessage(model, signIn)
    }
}

/** The stored networks and the connected one, each to be taken or left. */
@Composable
private fun Networks(model: PlacesViewModel, draft: Draft) {
    draft.wifis.forEach { stored ->
        val kept = stored.ssid !in draft.removed
        Network(stored.ssid, kept) {
            val connected = draft.wifi?.ssid == stored.ssid
            model.draft = draft.copy(
                removed = if (kept) draft.removed + stored.ssid else draft.removed - stored.ssid,
                // The connected access point goes and comes with its network.
                useWifi = if (connected) !kept else draft.useWifi,
            )
        }
    }
    draft.wifi?.takeIf { wifi -> draft.wifis.none { it.ssid == wifi.ssid } }?.let { wifi ->
        Network(wifi.ssid, draft.useWifi) { model.draft = draft.copy(useWifi = !draft.useWifi) }
    }
}

@Composable
private fun Network(name: String, used: Boolean, change: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_wifi), null, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = OwnType.text.copy(fontWeight = FontWeight.SemiBold))
            Text(
                stringResource(R.string.wifi_hint),
                style = OwnType.klein.copy(fontWeight = FontWeight.Normal),
                color = LocalOwnColors.current.leise,
            )
        }
        RowAction(stringResource(if (used) R.string.remove else R.string.add), onClick = change)
    }
    CardLine()
}

@Composable
private fun Buttons(model: PlacesViewModel, draft: Draft) {
    val colors = LocalOwnColors.current
    val stored = model.places.firstOrNull { it.id == draft.id }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        if (stored != null) {
            Button(
                { model.askDelete(stored) },
                Modifier.heightIn(min = 48.dp),
                enabled = !model.busy,
                colors = ButtonDefaults.buttonColors(containerColor = colors.grund, contentColor = colors.gefahr),
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) { Text(stringResource(R.string.delete), style = OwnType.knopf) }
        }
        Button(
            { model.act { model.save() } },
            Modifier.weight(1f).heightIn(min = 48.dp),
            enabled = draft.name.isNotBlank() && !model.busy,
        ) { Text(stringResource(R.string.save), style = OwnType.knopf) }
    }
}
