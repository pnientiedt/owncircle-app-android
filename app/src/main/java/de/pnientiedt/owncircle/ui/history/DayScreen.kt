package de.pnientiedt.owncircle.ui.history

import androidx.compose.ui.layout.layout
import de.pnientiedt.owncircle.ui.map.CreditText
import de.pnientiedt.owncircle.ui.map.MAP_SOURCE
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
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
import androidx.compose.material3.ButtonDefaults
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
import de.pnientiedt.owncircle.ui.parts.RoundButton
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.textLocale
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private const val LARGE_TEXT = 1.3f
private val LOW_HEIGHT = 560.dp
private val FIXED_HEIGHT = 640.dp
private val RING = 330.dp
private val SMALL = OwnType.klein.copy(fontWeight = FontWeight.Normal)
private val TINY = OwnType.menue.copy(fontSize = 10.sp, lineHeight = 14.sp)

/** The day of a person: a ring around a fixed map and a list; or the large map with a strip. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayScreen(
    model: DayViewModel,
    styles: MapStyles?,
    back: () -> Unit,
    signIn: (SignInMethod) -> Unit = {},
    /** Makes a place of a stay; null while that cannot be done. */
    savePlace: ((lat: Double, lon: Double) -> Unit)? = null,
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

    if (model.large && day != null) {
        BackHandler { model.full = false }
        FullMap(model, day, name, color, person, content, { failed = true }, map, ::title)
        return
    }
    BackHandler(onBack = back)
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) PickDate(model, target.date) { picking = false }
    val empty = day != null && day.segments.all { it.kind == "gap" }
    val head = @Composable {
        Head(model, target, name, back)
        DateRow(model, target) { picking = true }
    }
    val away = day?.takeIf { !empty }?.let {
        stringResource(R.string.day_away, distance(dayTotals(it.segments).second, LocalContext.current.textLocale()))
    }
    val course: LazyListScope.() -> Unit = {
        if (model.message != null) item("message") { Message(model, signIn) }
        when {
            model.status == DayStatus.NOT_SHARED -> item("shared") {
                Text(stringResource(R.string.day_not_shared, name), Modifier.padding(10.dp, 16.dp))
            }
            day == null && model.status == DayStatus.FAILED -> item("failed") {
                SideButton(stringResource(R.string.retry), Modifier.padding(vertical = 8.dp)) { model.retry() }
            }
            day == null -> item("loading") { Text(stringResource(R.string.loading), Modifier.padding(10.dp, 16.dp)) }
            else -> {
                item("sum") {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
                        Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.day_course), style = SMALL.copy(fontWeight = FontWeight.Bold))
                        if (away != null) Text(away, style = SMALL, color = LocalOwnColors.current.leise)
                    }
                }
                if (empty) {
                    item("empty") { Text(stringResource(R.string.day_no_data), Modifier.padding(horizontal = 10.dp)) }
                } else {
                    day.segments.forEach { segment ->
                        item("segment-${segment.from}-${segment.kind}") {
                            Entry(model, day, segment, color, title(segment), savePlace)
                        }
                    }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The ring stays and only the list scrolls, as long as there is room for both.
        val fixed = maxHeight >= FIXED_HEIGHT && LocalDensity.current.fontScale < LARGE_TEXT
        val size = minOf(RING, maxWidth - 60.dp)
        val ring: (@Composable () -> Unit)? = day?.takeIf { !empty && model.status != DayStatus.NOT_SHARED }?.let {
            { Ring(model, it, color, content, size, { failed = true }, map) }
        }
        val edges = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp)
        if (fixed) {
            Column(Modifier.fillMaxSize()) {
                head()
                ring?.invoke()
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = edges, content = course)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                item("head") { head() }
                if (ring != null) item("ring") { ring() }
                item("course") { Spacer(Modifier.height(4.dp)) }
                course()
            }
        }
    }
}

/** The name with the way back, and the rings of the others to change over to them. */
@Composable
private fun Head(model: DayViewModel, target: DayTarget, name: String, back: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 20.dp, top = 14.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(back, Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
        }
        Text(
            name, Modifier.widthIn(max = 180.dp).padding(start = 2.dp, end = 4.dp),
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
                        heading = other.heading,
                    )
                }
            }
        }
    }
}

/** The date between the two round buttons; a tap on it opens the calendar. */
@Composable
private fun DateRow(model: DayViewModel, target: DayTarget, pick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(
            R.drawable.ic_back, stringResource(R.string.day_previous), size = 44.dp,
            enabled = model.oldest?.let { target.date > it } != false,
        ) { model.step(-1) }
        // Takes what the arrows leave, so that a long date wraps and does not push them away.
        TextButton(pick, Modifier.weight(1f)) {
            val text = LocalOwnColors.current.text
            Icon(painterResource(R.drawable.ic_calendar), null, Modifier.size(18.dp), tint = text)
            Text(
                dateText(target.date, "EEEEdMMMM"),
                Modifier.weight(1f, fill = false).padding(start = 8.dp),
                color = text,
                textAlign = TextAlign.Center,
            )
        }
        RoundButton(
            R.drawable.ic_forward, stringResource(R.string.day_next), size = 44.dp,
            enabled = target.date < model.today(),
        ) { model.step(1) }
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
    // Only a chosen way sets the others back.
    val lines = day.segments.filter { it.kind == "trip" }.map {
        DayLine(route(day.track, it.from, it.to), faded = current?.kind == "trip" && current.from != it.from)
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
    size: Dp,
    failed: () -> Unit,
    map: DayMapSlot,
) {
    // Kept while scrolled out of sight: a new map loads its style again.
    val pinnable = LocalPinnableContainer.current
    DisposableEffect(pinnable) {
        val pin = pinnable?.pin()
        onDispose { pin?.release() }
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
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
            RoundButton(
                R.drawable.ic_expand, stringResource(R.string.day_large_map),
                Modifier.align(Alignment.BottomEnd).offset(10.dp, 2.dp), size = 44.dp,
            ) { model.full = true }
        }
        // The list starts 20 below the ring, as drawn.
        Box(Modifier.heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
            Text(
                MAP_SOURCE,
                Modifier.padding(horizontal = 16.dp),
                style = TINY,
                color = LocalOwnColors.current.leise,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun summary(segments: List<Segment>): String {
    val (places, meters) = dayTotals(segments)
    val away = distance(meters, LocalContext.current.textLocale())
    return stringResource(if (places == 1) R.string.day_summary_one else R.string.day_summary, places, away)
}

@Composable
private fun Entry(
    model: DayViewModel,
    day: Day,
    segment: Segment,
    person: Int,
    title: String,
    savePlace: ((Double, Double) -> Unit)?,
) {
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
    // "until 8:00 AM" is wider than "bis 08:00".
    val clockFull = context.textLocale().language == "de" || android.text.format.DateFormat.is24HourFormat(context)
    val large = LocalDensity.current.fontScale >= LARGE_TEXT
    val timeWidth = (if (clockFull) 66.dp else 88.dp) * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Surface(
        Modifier.fillMaxWidth().then(
            if (gap) Modifier else Modifier.semantics(mergeDescendants = true) { selected = chosen }
                .clickable(role = Role.Button) { model.select(segment.from) },
        ),
        shape = MaterialTheme.shapes.medium,
        color = if (chosen) colors.flaeche else Color.Transparent,
        contentColor = colors.text,
    ) {
        Column {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(time, Modifier.width(timeWidth), style = SMALL, color = colors.leise)
                Box(Modifier.width(14.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(if (segment.kind == "trip") 4.dp else 14.dp, 14.dp).background(dot, CircleShape),
                    )
                }
                val bold = OwnType.text.copy(fontWeight = FontWeight.SemiBold)
                // With large text there is no room for both side by side.
                if (large) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = bold)
                        Text(detail, style = SMALL, color = colors.leise)
                    }
                } else {
                    Text(title, Modifier.weight(1f), style = bold)
                    Text(detail, style = SMALL, color = colors.leise)
                }
            }
            val lat = segment.lat
            val lon = segment.lon
            if (chosen && savePlace != null && segment.kind == "stay" && segment.placeId == null && lat != null && lon != null) {
                // As drawn: under the title, reaching 6 into the row above.
                TextButton(
                    { savePlace(lat, lon) },
                    Modifier
                        .layout { measurable, constraints ->
                            val button = measurable.measure(constraints)
                            val up = 6.dp.roundToPx()
                            layout(button.width, button.height - up) { button.place(0, -up) }
                        }
                        // The column of the titles; large text takes the width it needs.
                        .padding(start = if (large) 10.dp else timeWidth + 44.dp)
                        .heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.link),
                    contentPadding = PaddingValues(end = 12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_place_pin), null, Modifier.padding(end = 6.dp).size(18.dp))
                    Text(stringResource(R.string.save_as_place), style = OwnType.knopf.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                }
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
    who: DayPerson?,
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
        val room = maxHeight - 120.dp
        if (content != null) {
            map(content.copy(viewKey = "${content.viewKey}:$whole"), true, zoom, failed, Modifier.fillMaxSize())
        } else {
            Text(stringResource(R.string.map_unavailable), Modifier.align(Alignment.Center), color = colors.leise)
        }
        val buttons = @Composable {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundButton(R.drawable.ic_plus, stringResource(R.string.day_zoom_in), floating = true) {
                    zoom = Zoom(zoom.request + 1, 1)
                }
                RoundButton(R.drawable.ic_minus, stringResource(R.string.day_zoom_out), floating = true) {
                    zoom = Zoom(zoom.request + 1, -1)
                }
                RoundButton(R.drawable.ic_all, stringResource(R.string.day_show_all), floating = true) {
                    model.select(null)
                    whole++
                }
            }
        }
        val attribution = @Composable { CreditText() }
        val panel = @Composable { modifier: Modifier ->
            Surface(
                modifier,
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.flaeche,
                shadowElevation = 6.dp,
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp),
                ) {
                    DayBar(
                        dayParts(day.segments, model.zone()), person, model.places,
                        Modifier.clearAndSetSemantics {}, height = 22.dp, large = true, selected = model.selected,
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}, Arrangement.SpaceBetween) {
                        listOf("0", "6", "12", "18", "24").forEach {
                            Text(it, style = OwnType.menue, color = colors.leise)
                        }
                    }
                    Row(
                        Modifier.padding(top = 10.dp),
                        Arrangement.spacedBy(8.dp),
                        Alignment.CenterVertically,
                    ) {
                        RoundButton(R.drawable.ic_back, stringResource(R.string.day_previous_section), ground = colors.grund) {
                            model.next(-1)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                current?.let(title) ?: stringResource(R.string.day_whole),
                                style = OwnType.abschnitt,
                                textAlign = TextAlign.Center,
                            )
                            Text(sub, style = OwnType.text.copy(fontSize = 14.sp), color = colors.leise, textAlign = TextAlign.Center)
                        }
                        RoundButton(R.drawable.ic_forward, stringResource(R.string.day_next_section), ground = colors.grund) {
                            model.next(1)
                        }
                    }
                    if (low) attribution()
                }
            }
        }
        // The map reaches behind the bars of the system, the controls stay clear of them.
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                Modifier.align(Alignment.TopStart).padding(start = 16.dp, end = 16.dp, top = 20.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically,
            ) {
                RoundButton(R.drawable.ic_back, stringResource(R.string.day_back_to_ring), floating = true) {
                    model.full = false
                }
                Surface(shape = CircleShape, color = colors.flaeche, shadowElevation = 4.dp) {
                    Row(
                        Modifier.padding(start = 4.dp, end = 18.dp, top = 4.dp, bottom = 4.dp),
                        Arrangement.spacedBy(10.dp),
                        Alignment.CenterVertically,
                    ) {
                        PersonRing(
                            name, person, who?.state ?: PersonState.PLACE, name,
                            size = 40.dp, heading = who?.heading,
                        )
                        Text(dateText(LocalDate.parse(day.date), "EEEdMMMM"), style = OwnType.knopf)
                    }
                }
            }
            if (low) {
                Row(Modifier.align(Alignment.BottomCenter).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                    panel(Modifier.weight(1f).heightIn(max = room))
                    buttons()
                }
            } else {
                Column(Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                        // Wraps with large text, instead of taking the room of the buttons.
                        Box(Modifier.weight(1f, fill = false).padding(bottom = 6.dp)) { attribution() }
                        Box(Modifier.padding(bottom = 56.dp)) { buttons() }
                    }
                    panel(Modifier.fillMaxWidth())
                }
            }
        }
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
