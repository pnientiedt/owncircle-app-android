package de.pnientiedt.owncircle.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.Day
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.EntryTime
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.domain.dayTotals
import de.pnientiedt.owncircle.domain.distance
import de.pnientiedt.owncircle.domain.duration
import de.pnientiedt.owncircle.domain.entryTime
import de.pnientiedt.owncircle.domain.route
import de.pnientiedt.owncircle.ui.Message
import de.pnientiedt.owncircle.ui.clockText
import de.pnientiedt.owncircle.ui.map.DayBar
import de.pnientiedt.owncircle.ui.map.dayParts
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.textLocale
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private const val ATTRIBUTION = "© OpenStreetMap, OpenFreeMap"
private const val LARGE_TEXT = 1.3f
private val LOW_HEIGHT = 560.dp

/** The day of a person: a ring around a fixed map and a list; or the large map with a strip. */
@Composable
fun DayScreen(
    model: DayViewModel,
    styles: MapStyles?,
    back: () -> Unit,
    signIn: (SignInMethod) -> Unit = {},
    map: DayMapSlot = { content, free, zoom, failed, modifier -> NativeDayMap(content, free, zoom, failed, modifier) },
) {
    val target = model.open ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // A map that did not load gets another chance.
            failed = false
            model.watch()
        }
    }
    val person = model.people.find { it.id == target.personId }
    val name = person?.name.orEmpty()
    val color = person?.color ?: 0
    val style = styles?.let { if (LocalOwnColors.current.dark) it.dark else it.light }
    val day = model.day
    val unnamed = stringResource(R.string.day_stay)
    val moving = stringResource(R.string.state_moving)
    val gap = stringResource(R.string.day_no_data_entry)
    fun title(segment: Segment) = when (segment.kind) {
        "gap" -> gap
        "trip" -> moving
        else -> segment.name ?: segment.address ?: unnamed
    }
    val content = if (style != null && day != null && !failed) {
        mapContent(style, color, day, model.selected, model.places, model.full, ::title)
    } else {
        null
    }

    if (model.full && day != null) {
        BackHandler { model.full = false }
        FullMap(model, day, name, color, content, { failed = true }, map, ::title)
        return
    }
    BackHandler(onBack = back)
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) PickDate(model, target.date) { picking = false }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item("head") {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(back, Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                }
                Text(
                    name, Modifier.widthIn(max = 180.dp).padding(horizontal = 4.dp),
                    style = OwnType.titel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                // Scrolls, so that many people do not push the name or each other off the screen.
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        model.people.filter { it.id != target.personId }.forEach { other ->
                            val switch = stringResource(R.string.day_switch_to, other.name)
                            PersonRing(
                                other.name, other.color, other.state, switch,
                                Modifier.padding(start = 4.dp).clickable(role = Role.Button) { model.person(other.id) }
                                    .semantics { contentDescription = switch },
                                size = 44.dp,
                            )
                        }
                    }
                }
            }
        }
        item("date") {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton(
                    { model.step(-1) },
                    Modifier.size(48.dp),
                    enabled = model.oldest?.let { target.date > it } != false,
                ) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.day_previous)) }
                // Takes what the arrows leave, so that a long date wraps and does not push them away.
                TextButton({ picking = true }, Modifier.weight(1f)) {
                    Text(
                        dateText(target.date, "EEEEdMMMM"),
                        color = LocalOwnColors.current.text,
                        textAlign = TextAlign.Center,
                    )
                }
                IconButton({ model.step(1) }, Modifier.size(48.dp), enabled = target.date < model.today()) {
                    Icon(painterResource(R.drawable.ic_forward), stringResource(R.string.day_next))
                }
            }
        }
        if (model.message != null) item("message") { Message(model, signIn) }
        when {
            model.status == DayStatus.NOT_SHARED -> item("shared") {
                Text(stringResource(R.string.day_not_shared, name), Modifier.padding(vertical = 16.dp))
            }
            day == null && model.status == DayStatus.FAILED -> item("failed") {
                SideButton(stringResource(R.string.retry), Modifier.padding(vertical = 8.dp)) { model.retry() }
            }
            day == null -> item("loading") { Text(stringResource(R.string.loading), Modifier.padding(vertical = 16.dp)) }
            else -> {
                val empty = day.segments.all { it.kind == "gap" }
                if (!empty) {
                    item("ring") { Ring(model, day, color, content, { failed = true }, map) }
                }
                item("sum") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.day_course), style = OwnType.abschnitt)
                        if (!empty) {
                            Text(
                                summary(day.segments), Modifier.padding(start = 8.dp),
                                style = OwnType.klein, color = LocalOwnColors.current.leise,
                            )
                        }
                    }
                }
                if (empty) {
                    item("empty") { Text(stringResource(R.string.day_no_data)) }
                } else {
                    day.segments.forEach { segment ->
                        item("segment-${segment.from}-${segment.kind}") {
                            Entry(model, day, segment, color, title(segment))
                        }
                    }
                    item("large") {
                        MainButton(stringResource(R.string.day_large_map), Modifier.padding(vertical = 12.dp)) {
                            model.full = true
                        }
                    }
                }
            }
        }
    }
}

private fun mapContent(
    style: String,
    person: Int,
    day: Day,
    selected: Long?,
    places: Map<String, Int>,
    full: Boolean,
    title: (Segment) -> String,
): DayMapContent {
    val current = day.segments.find { it.from == selected && it.kind != "gap" }
    val lines = day.segments.filter { it.kind == "trip" }.map {
        DayLine(route(day.track, it.from, it.to), faded = current != null && current.from != it.from)
    }
    val stays = LinkedHashMap<String, DayStay>()
    day.segments.filter { it.kind == "stay" }.forEach {
        val lat = it.lat ?: return@forEach
        val lon = it.lon ?: return@forEach
        val spot = it.placeId ?: "$lat,$lon"
        if (spot !in stays || it.from == current?.from) {
            stays[spot] = DayStay(lat, lon, places[it.placeId], it.from == current?.from, title(it))
        }
    }
    val all = day.track.map { GeoPoint(it[1], it[2]) } + stays.values.map { GeoPoint(it.lat, it.lon) }
    // In the ring the map stays where it is; on its own it follows the chosen segment.
    val view = when {
        !full || current == null -> all
        current.kind == "stay" && current.lat != null && current.lon != null ->
            listOf(GeoPoint(current.lat, current.lon))
        else -> route(day.track, current.from, current.to)
    }
    val key = if (full) "${day.date}:${current?.from}" else "${day.date}:${day.to}"
    return DayMapContent(style, person, lines, stays.values.toList(), view, "${day.personId}:$key")
}

@Composable
private fun Ring(
    model: DayViewModel,
    day: Day,
    color: Int,
    content: DayMapContent?,
    failed: () -> Unit,
    map: DayMapSlot,
) {
    // Kept while scrolled out of sight: a new map loads its style again.
    val pinnable = LocalPinnableContainer.current
    DisposableEffect(pinnable) {
        val pin = pinnable?.pin()
        onDispose { pin?.release() }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth(0.9f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Surface(Modifier.fillMaxSize(0.76f).clip(CircleShape), color = LocalOwnColors.current.spur) {
                if (content != null) {
                    map(content, false, Zoom(), failed, Modifier.fillMaxSize().clip(CircleShape))
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.map_unavailable),
                            Modifier.padding(16.dp),
                            color = LocalOwnColors.current.leise,
                        )
                    }
                }
            }
            // On top, so that the map below does not take any touch.
            DayDial(
                day.segments, model.zone(), color, model.places, model.selected,
                stringResource(R.string.day_ring), model::select, Modifier.fillMaxSize(),
            )
        }
        Text(ATTRIBUTION, style = OwnType.menue, color = LocalOwnColors.current.leise)
    }
}

@Composable
private fun summary(segments: List<Segment>): String {
    val (places, meters) = dayTotals(segments)
    val away = distance(meters, LocalContext.current.textLocale())
    return stringResource(if (places == 1) R.string.day_summary_one else R.string.day_summary, places, away)
}

@Composable
private fun Entry(model: DayViewModel, day: Day, segment: Segment, person: Int, title: String) {
    val context = LocalContext.current
    val colors = LocalOwnColors.current
    val past = LocalDate.parse(day.date) < model.today()
    fun clock(at: Long) = clockText(context, at, model.zone())
    val time = when (val entry = entryTime(segment, day.from, day.to, past)) {
        is EntryTime.Until -> stringResource(R.string.day_until, clock(entry.at))
        is EntryTime.From -> stringResource(R.string.day_from, clock(entry.at))
        is EntryTime.At -> clock(entry.at)
    }
    val length = duration(segment.to - segment.from)
    val first = segment.from == day.from
    val last = past && segment.to == day.to
    val detail = when {
        segment.kind == "trip" ->
            stringResource(R.string.day_leg, distance(segment.meters ?: 0, context.textLocale()), length)
        segment.kind == "stay" && first && !last -> stringResource(R.string.day_overnight)
        segment.kind == "stay" && last && !first -> stringResource(R.string.day_until_midnight)
        else -> length
    }
    val chosen = model.selected == segment.from
    val gap = segment.kind == "gap"
    val dot = when (segment.kind) {
        "gap" -> colors.spur
        "trip" -> colors.person(person)
        else -> model.places[segment.placeId]?.let(colors::place) ?: colors.halt
    }
    Surface(
        Modifier.fillMaxWidth().then(
            if (gap) Modifier else Modifier.semantics(mergeDescendants = true) { selected = chosen }
                .clickable(role = Role.Button) { model.select(segment.from) },
        ),
        shape = MaterialTheme.shapes.medium,
        color = if (chosen) colors.flaeche else colors.grund,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(time, Modifier.width(72.dp), style = OwnType.klein, color = colors.leise)
            Box(Modifier.width(14.dp), contentAlignment = Alignment.Center) {
                Surface(
                    Modifier.size(if (segment.kind == "trip") 4.dp else 14.dp, 14.dp),
                    shape = CircleShape,
                    color = dot,
                ) {}
            }
            // With large text there is no room for both side by side.
            if (LocalDensity.current.fontScale >= LARGE_TEXT) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = OwnType.zeile)
                    Text(detail, style = OwnType.klein, color = colors.leise)
                }
            } else {
                Text(title, Modifier.weight(1f), style = OwnType.zeile)
                Text(detail, style = OwnType.klein, color = colors.leise)
            }
        }
    }
}

@Composable
private fun FullMap(
    model: DayViewModel,
    day: Day,
    name: String,
    person: Int,
    content: DayMapContent?,
    failed: () -> Unit,
    map: DayMapSlot,
    title: (Segment) -> String,
) {
    val context = LocalContext.current
    val colors = LocalOwnColors.current
    var zoom by remember { mutableStateOf(Zoom()) }
    var whole by remember { mutableStateOf(0) }
    val current = day.segments.find { it.from == model.selected && it.kind != "gap" }
    fun clock(at: Long) = clockText(context, at, model.zone())
    val past = LocalDate.parse(day.date) < model.today()
    val sub = if (current == null) {
        summary(day.segments)
    } else {
        val entry = entryTime(current, day.from, day.to, past)
        val range = when {
            current.kind == "stay" && entry is EntryTime.Until -> stringResource(R.string.day_until, clock(current.to))
            current.kind == "stay" && entry is EntryTime.From -> stringResource(R.string.day_from, clock(current.from))
            else -> stringResource(R.string.day_range, clock(current.from), clock(current.to))
        }
        if (current.kind == "trip") "$range · ${distance(current.meters ?: 0, context.textLocale())}" else range
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Not enough height for the buttons above the panel: in landscape, or with large text.
        val low = maxHeight < LOW_HEIGHT
        // Below the back button and the title.
        val room = maxHeight - 96.dp
        if (content != null) {
            map(content.copy(viewKey = "${content.viewKey}:$whole"), true, zoom, failed, Modifier.fillMaxSize())
        } else {
            Text(stringResource(R.string.map_unavailable), Modifier.align(Alignment.Center), color = colors.leise)
        }
        Row(Modifier.align(Alignment.TopStart).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            RoundButton(R.drawable.ic_back, R.string.day_back_to_ring) { model.full = false }
            Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.flaeche, shadowElevation = 2.dp) {
                Text(
                    listOf(name, dateText(LocalDate.parse(day.date), "EEEdMMM")).filter { it.isNotEmpty() }
                        .joinToString(" · "),
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = OwnType.knopf,
                )
            }
        }
        val buttons = @Composable {
            RoundButton(R.drawable.ic_plus, R.string.day_zoom_in) { zoom = Zoom(zoom.request + 1, 1) }
            RoundButton(R.drawable.ic_minus, R.string.day_zoom_out) { zoom = Zoom(zoom.request + 1, -1) }
            RoundButton(R.drawable.ic_all, R.string.day_show_all) {
                model.select(null)
                whole++
            }
        }
        val panel = @Composable { modifier: Modifier ->
            Surface(
                modifier,
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.flaeche,
                shadowElevation = 4.dp,
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    DayBar(
                        dayParts(day.segments, model.zone()), person, model.places,
                        Modifier.clearAndSetSemantics {}, height = 24.dp, selected = model.selected,
                    )
                    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.SpaceBetween) {
                        listOf("0", "6", "12", "18", "24").forEach {
                            Text(it, style = OwnType.menue, color = colors.leise)
                        }
                    }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RoundButton(R.drawable.ic_back, R.string.day_previous_section) { model.next(-1) }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                current?.let(title) ?: stringResource(R.string.day_whole),
                                style = OwnType.abschnitt,
                            )
                            Text(sub, style = OwnType.klein, color = colors.leise)
                        }
                        RoundButton(R.drawable.ic_forward, R.string.day_next_section) { model.next(1) }
                    }
                    Text(ATTRIBUTION, style = OwnType.menue, color = colors.leise)
                }
            }
        }
        if (low) {
            Row(Modifier.align(Alignment.BottomCenter).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                panel(Modifier.weight(1f).heightIn(max = room))
                Column { buttons() }
            }
        } else {
            Column(Modifier.align(Alignment.BottomCenter).padding(12.dp), horizontalAlignment = Alignment.End) {
                buttons()
                panel(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun RoundButton(icon: Int, label: Int, onClick: () -> Unit) {
    Surface(Modifier.padding(2.dp), shape = CircleShape, color = LocalOwnColors.current.flaeche, shadowElevation = 2.dp) {
        IconButton(onClick, Modifier.size(48.dp)) { Icon(painterResource(icon), stringResource(label)) }
    }
}

/** A date in words, in the order and language of the app. */
@Composable
fun dateText(date: LocalDate, skeleton: String): String {
    val locale = LocalContext.current.textLocale()
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton)
    return DateTimeFormatter.ofPattern(pattern, locale).format(date)
}

private fun LocalDate.millis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickDate(model: DayViewModel, date: LocalDate, done: () -> Unit) {
    val from = model.oldest
    val to = model.today()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = date.millis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                utcTimeMillis <= to.millis() && (from == null || utcTimeMillis >= from.millis())
        },
    )
    DatePickerDialog(
        onDismissRequest = done,
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { model.date(LocalDate.ofEpochDay(it / 86_400_000)) }
                done()
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(done) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(state) }
}
