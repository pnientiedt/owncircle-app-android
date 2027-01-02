package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import de.pnientiedt.owncircle.api.SearchHit
import de.pnientiedt.owncircle.tracking.WifiSuggestion
import de.pnientiedt.owncircle.ui.history.dateText
import de.pnientiedt.owncircle.ui.map.ageText
import de.pnientiedt.owncircle.ui.parts.LeadRow
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.SwitchRow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import de.pnientiedt.owncircle.ui.map.CreditText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.em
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

/** Where the sheet starts; with suggestions it takes more of the screen and leaves less of the map. */
private val SHEET_TOP = 372.dp
private val SHEET_TOP_MORE = 202.dp

/** At most this much of a low screen stays to the map. */
private const val MAP_SHARE = 0.45f

/** The pin points at a spot this far above the sheet. */
private val ABOVE_SHEET = 140.dp
private val ABOVE_SHEET_MORE = 49.dp
private val LEAST_CENTRE = 100.dp

/** The corners of the sheet, behind which the map goes on. */
private val CORNER = 28.dp

/** The circle grows with the radius up to this size; a larger one zooms the map out instead. */
private const val LARGEST = 100.0

/** A circle of 100 m is 80 dp, as drawn. */
private const val CLOSEST = 1.25

private val THUMB = 16.dp

/** How many metres one dp of the map stands for. */
fun metersPerDp(radius: Double): Double = maxOf(CLOSEST, radius / LARGEST)

/** A place being made or edited: the map under its pin, and the sheet with everything about it. */
@Composable
fun PlaceScreen(
    model: PlacesViewModel,
    style: String?,
    signIn: (SignInMethod) -> Unit = {},
    map: PlaceMapSlot = { chosen, lat, lon, scale, centre, moved, modifier ->
        NativePlaceMap(chosen, lat, lon, scale, centre, moved, modifier)
    },
) {
    ConfirmDialog(model)
    val draft = model.draft ?: return
    val found = model.found
    val hits = (found as? Search.Hits)?.hits?.takeIf { it.isNotEmpty() }
    BackHandler(onBack = { if (found != null) model.clearSearch() else model.close() })
    val colors = LocalOwnColors.current
    val color = colors.place(model.colorOf(draft))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        val more = draft.suggestions.isNotEmpty() && hits == null
        val sheetTop = min(if (more) SHEET_TOP_MORE else SHEET_TOP, screen * MAP_SHARE)
        val centre = max(sheetTop - if (more) ABOVE_SHEET_MORE else ABOVE_SHEET, LEAST_CENTRE)
        Box(Modifier.fillMaxWidth().height(sheetTop + CORNER)) {
            if (style != null) {
                map(style, draft.lat, draft.lon, draft.scale, centre, model::move, Modifier.fillMaxSize())
            }
            Pin(draft, color, centre)
        }
        // With large text a notice of the search reaches down to the hint.
        val crowded = found != null && LocalDensity.current.fontScale > 1.3f
        MapNotes(sheetTop, hint = !more && hits == null && !crowded, source = style != null)
        Surface(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(screen - sheetTop),
            shape = RoundedCornerShape(topStart = CORNER, topEnd = CORNER),
            color = colors.flaeche,
        ) {
            BoxWithConstraints {
                val least = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(
                        Modifier
                            .heightIn(min = least)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                                ),
                            )
                            .padding(20.dp),
                        // The buttons stand at the bottom of the screen.
                        Arrangement.SpaceBetween,
                    ) {
                        if (hits != null) {
                            Hits(hits, model::choose)
                        } else {
                            Settings(model, draft, color, signIn)
                            Buttons(model, draft)
                        }
                    }
                }
            }
        }
        Top(model, found)
    }
}

/** The way back and the search, and below them what became of it. */
@Composable
private fun Top(model: PlacesViewModel, found: Search?) {
    Column(
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = 14.dp, end = 16.dp, top = 18.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(
                R.drawable.ic_back,
                stringResource(R.string.back),
                size = 48.dp,
                floating = true,
                onClick = model::close,
            )
            SearchField(model, Modifier.weight(1f))
        }
        val notice = when (found) {
            is Search.Failed ->
                if (found.busy) R.string.search_busy to R.string.search_busy_text
                else R.string.search_down to R.string.search_down_text
            is Search.Hits -> (R.string.search_none to R.string.search_none_text).takeIf { found.hits.isEmpty() }
            else -> null
        }
        if (notice != null) {
            Notice(
                stringResource(notice.first),
                Modifier.padding(start = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
                text = stringResource(notice.second),
                overMap = true,
            )
        }
        if (found == Search.Running) {
            Surface(shape = CircleShape, color = LocalOwnColors.current.flaeche) {
                Text(stringResource(R.string.loading), Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = OwnType.klein)
            }
        }
    }
}

/** Only submitting asks the search; typing asks nothing. */
@Composable
private fun SearchField(model: PlacesViewModel, modifier: Modifier = Modifier) {
    val colors = LocalOwnColors.current
    val language = LocalContext.current.textLocale().language
    val keyboard = LocalSoftwareKeyboardController.current
    val label = stringResource(R.string.search_address)
    val style = OwnType.eingabe.copy(color = colors.text, fontWeight = FontWeight.Normal)
    Surface(modifier, shape = CircleShape, color = colors.flaeche, shadowElevation = 4.dp) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp), tint = colors.leise)
            BasicTextField(
                model.query,
                { model.query = it.take(200) },
                Modifier.weight(1f).padding(start = 12.dp, end = 4.dp).testTag("search")
                    .semantics { contentDescription = label },
                textStyle = style,
                singleLine = true,
                cursorBrush = SolidColor(colors.link),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    model.act { model.search(language) }
                }),
                decorationBox = { input ->
                    if (model.query.isEmpty()) {
                        Text(
                            label,
                            Modifier.clearAndSetSemantics {},
                            style = style,
                            color = colors.leise,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    input()
                },
            )
            if (model.query.isNotEmpty()) {
                IconButton(model::clearSearch) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.search_clear), Modifier.size(18.dp))
                }
            }
        }
    }
}

/** The hits in the place of the form. */
@Composable
private fun Hits(hits: List<SearchHit>, choose: (SearchHit) -> Unit) {
    val colors = LocalOwnColors.current
    Column {
        Text(
            pluralStringResource(R.plurals.search_hits, hits.size, hits.size),
            Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = OwnType.titel.copy(fontSize = 24.sp),
        )
        hits.forEachIndexed { index, hit ->
            if (index > 0) CardLine()
            LeadRow(
                hit.name,
                detail = hit.detail,
                leading = {
                    Icon(painterResource(R.drawable.ic_place_pin), null, Modifier.size(22.dp), tint = colors.leise)
                },
                modifier = Modifier.heightIn(min = 64.dp),
                onClick = { choose(hit) },
            )
        }
    }
    Text(
        stringResource(R.string.search_more) + "\n" + stringResource(R.string.search_source),
        Modifier.padding(top = 20.dp),
        style = OwnType.klein.copy(fontWeight = FontWeight.Normal),
        color = colors.leise,
    )
}

/** The circle of the place with the pin that points at its middle; the map moves beneath them. */
@Composable
private fun Pin(draft: Draft, color: Color, centre: Dp) {
    val colors = LocalOwnColors.current
    val radius = (draft.radius / draft.scale).toFloat().dp
    Box(Modifier.fillMaxSize().testTag("pin")) {
        Canvas(Modifier.fillMaxSize()) {
            val tip = Offset(size.width / 2, centre.toPx())
            drawCircle(color.copy(alpha = 0.14f), radius.toPx(), tip)
            drawCircle(color, radius.toPx(), tip, style = Stroke(3.dp.toPx()))
            drawOval(Color.Black.copy(alpha = 0.22f), tip - Offset(7.dp.toPx(), 3.dp.toPx()), Size(14.dp.toPx(), 6.dp.toPx()))
            // A drop: the head, and from its sides down to the tip.
            val head = tip - Offset(0f, 36.dp.toPx())
            val size = 22.dp.toPx()
            val drop = Path().apply {
                arcTo(Rect(head, size), 45f, -270f, forceMoveTo = true)
                quadraticTo(head.x - size * 0.45f, head.y + size * 1.15f, tip.x, tip.y)
                quadraticTo(head.x + size * 0.45f, head.y + size * 1.15f, head.x + size * 0.707f, head.y + size * 0.707f)
                close()
            }
            drawPath(drop, color)
            drawPath(drop, colors.flaeche, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
        }
        val symbol = stringResource(draft.symbol.title)
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = centre - 47.dp)
                .size(22.dp)
                .semantics { contentDescription = symbol },
        ) {
            Icon(painterResource(draft.symbol.drawable), null, Modifier.fillMaxSize(), tint = colors.aufPerson)
        }
    }
}

/** Above the sheet: how the place is chosen, and whose map this is. */
@Composable
private fun MapNotes(sheetTop: Dp, hint: Boolean, source: Boolean) {
    val colors = LocalOwnColors.current
    Box(Modifier.fillMaxWidth().height(sheetTop - 4.dp), contentAlignment = Alignment.BottomStart) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
            if (hint) {
                Surface(
                    Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 16.dp).testTag("moveHint"),
                    shape = CircleShape,
                    color = colors.text,
                    contentColor = colors.flaeche,
                ) {
                    Text(
                        stringResource(R.string.move_hint),
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        style = OwnType.klein.copy(fontWeight = FontWeight.SemiBold),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (source) {
                CreditText(Modifier.padding(start = 8.dp).testTag("attribution"))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Settings(model: PlacesViewModel, draft: Draft, color: Color, signIn: (SignInMethod) -> Unit) {
    val colors = LocalOwnColors.current
    val small = OwnType.klein.copy(fontWeight = FontWeight.SemiBold)
    var choosing by rememberSaveable(draft.id) { mutableStateOf(false) }
    // As drawn: 14 between the parts, less where whose position it is or suggestions need the room.
    val gap = when {
        draft.suggestions.isNotEmpty() -> 8.dp
        draft.origin != null -> 12.dp
        else -> 14.dp
    }
    // With suggestions the field and the radius sit 1 lower each, as drawn.
    val lower = if (draft.suggestions.isNotEmpty()) 1.dp else 0.dp
    Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(gap)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(if (model.isNew(draft)) R.string.new_place else R.string.place_edit),
                style = OwnType.titel.copy(fontSize = 24.sp, lineHeight = 1.35.em),
            )
            draft.origin?.let { Whose(it) }
        }
        Row(
            Modifier.padding(top = lower), Arrangement.spacedBy(12.dp), Alignment.Bottom,
        ) {
            SymbolButton(draft.symbol, color) { choosing = true }
            Field(
                stringResource(R.string.place_name),
                draft.name,
                { model.draft = draft.copy(name = it.take(50)) },
                Modifier.weight(1f),
                placeholder = stringResource(R.string.place_name_example),
            )
        }
        if (choosing) {
            // The draft of the moment of the tap, not of when the sheet opened
            SymbolSheet(draft.symbol, color, { model.draft = model.draft?.copy(picked = it) }) { choosing = false }
        }
        Column(Modifier.padding(top = lower)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(stringResource(R.string.radius_label), style = small, color = colors.leise)
                Text(stringResource(R.string.meters, draft.radius.roundToInt()), style = small)
            }
            Slider(
                draft.radius.toFloat(),
                {
                    val meters = (it / 50).roundToInt() * 50.0
                    // Only a change zooms the map, not a finger that rests on the slider.
                    if (meters != draft.radius) model.radius(meters)
                },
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

/** Whose position the new place was started at. */
@Composable
private fun Whose(origin: Origin) {
    val parts = listOfNotNull(
        stringResource(R.string.at_person, origin.name),
        origin.lastSeen?.let { ageText(System.currentTimeMillis() - it) },
        origin.accuracy?.let { stringResource(R.string.accurate_to, it.roundToInt()) },
    )
    Text(
        parts.joinToString(", "),
        style = OwnType.klein.copy(fontWeight = FontWeight.Normal, lineHeight = 19.sp),
        color = LocalOwnColors.current.leise,
    )
}

/**
 * The networks of the place. A new place takes the connected one, if one is there; one without any
 * shows what was seen there.
 */
@Composable
private fun Networks(model: PlacesViewModel, draft: Draft) {
    if (draft.fresh) {
        Remember(model, draft)
        return
    }
    if (draft.suggestions.isNotEmpty()) Suggestions(model, draft)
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
    draft.wifi
        ?.takeIf { wifi -> draft.wifis.none { it.ssid == wifi.ssid } && draft.suggestions.none { it.ssid == wifi.ssid } }
        ?.let { wifi -> Network(wifi.ssid, draft.useWifi) { model.draft = draft.copy(useWifi = !draft.useWifi) } }
}

@Composable
private fun Remember(model: PlacesViewModel, draft: Draft) {
    val wifi = draft.connected
    if (wifi != null) {
        SwitchRow(
            stringResource(R.string.remember_wifi, wifi.ssid),
            stringResource(R.string.wifi_hint),
            draft.useWifi,
        ) { model.draft = draft.copy(useWifi = it) }
    } else {
        LeadRow(
            stringResource(R.string.no_wifi_yet),
            detail = stringResource(R.string.no_wifi_yet_hint),
            leading = { Icon(painterResource(R.drawable.ic_wifi), null, Modifier.size(24.dp)) },
            space = 0.dp,
        )
    }
    CardLine()
}

@Composable
private fun Suggestions(model: PlacesViewModel, draft: Draft) {
    val colors = LocalOwnColors.current
    val small = OwnType.klein.copy(fontWeight = FontWeight.Normal)
    Text(
        pluralStringResource(R.plurals.wifi_missing, draft.suggestions.size, draft.suggestions.size),
        style = OwnType.abschnitt.copy(fontSize = 17.sp, lineHeight = 1.35.em),
    )
    Text(
        stringResource(R.string.wifi_why),
        Modifier.padding(top = 2.dp, bottom = 8.dp),
        style = small.copy(lineHeight = 18.sp),
        color = colors.leise,
    )
    draft.suggestions.forEach { found ->
        CardLine()
        Suggestion(found, draft.choices[found.ssid]) { model.choose(found.ssid, it) }
    }
    CardLine(Modifier.padding(vertical = 9.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestion(found: WifiSuggestion, choice: Boolean?, choose: (Boolean?) -> Unit) {
    val colors = LocalOwnColors.current
    val small = OwnType.klein.copy(fontWeight = FontWeight.Normal)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(14.dp)) {
        Icon(painterResource(R.drawable.ic_wifi), null, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(found.ssid, style = OwnType.text.copy(fontWeight = FontWeight.SemiBold))
            Text(
                pluralStringResource(R.plurals.wifi_seen, found.days, found.days, seen(found.lastSeen)),
                style = small,
                color = colors.leise,
            )
            if (choice != null) {
                Text(
                    stringResource(if (choice) R.string.will_add else R.string.will_ignore),
                    Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = small.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                if (choice == null) {
                    WifiAction(R.string.add, found.ssid, colors.link) { choose(true) }
                    WifiAction(R.string.ignore, found.ssid, colors.leise) { choose(false) }
                } else {
                    WifiAction(R.string.undo, found.ssid, colors.link) { choose(null) }
                }
            }
        }
    }
}

/** A word to tap that tells a screen reader which network it is for. */
@Composable
private fun WifiAction(word: Int, ssid: String, color: Color, onClick: () -> Unit) {
    val action = stringResource(word)
    val said = stringResource(R.string.wifi_action, action, ssid)
    TextButton(
        onClick,
        Modifier.heightIn(min = 48.dp).semantics { contentDescription = said },
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(
            action, Modifier.clearAndSetSemantics {},
            style = OwnType.knopf.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun seen(at: Long): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        day >= today -> stringResource(R.string.seen_today)
        day == today.minusDays(1) -> stringResource(R.string.seen_yesterday)
        else -> stringResource(R.string.seen_on, dateText(day, "dMMM"))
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
