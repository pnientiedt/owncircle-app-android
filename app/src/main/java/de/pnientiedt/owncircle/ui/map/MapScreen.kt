package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.domain.personState
import de.pnientiedt.owncircle.live.LiveMode
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.ui.Message
import de.pnientiedt.owncircle.ui.clockText
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.RoundButton
import de.pnientiedt.owncircle.ui.rememberTick
import de.pnientiedt.owncircle.ui.sinceText
import de.pnientiedt.owncircle.ui.statusText
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The live map with the persons of the circle below it. */
@Composable
fun MapScreen(
    model: MapViewModel,
    problems: () -> List<StatusProblem>,
    openStatus: () -> Unit,
    openCircle: () -> Unit,
    signIn: (SignInMethod) -> Unit = {},
    openDay: (String) -> Unit = {},
    createHere: (MemberState) -> Unit = {},
    map: MapSlot = { content, camera, failed, modifier -> NativeMap(content, camera, failed, modifier) },
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Only while the screen is visible: no connection and no request in the background.
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // A map that did not load gets another chance.
            failed = false
            model.watch()
        }
    }

    val context = LocalContext.current
    val tick = rememberTick()
    val members by model.live.members.collectAsState()
    val mode by model.live.mode.collectAsState()
    val asOf by model.live.asOf.collectAsState()
    val selected by model.selected.collectAsState()
    val failure by model.live.failure.collectAsState()
    LaunchedEffect(failure) { model.liveFailed(failure) }
    // The network is back: so may be the map.
    LaunchedEffect(mode) { if (mode == LiveMode.LIVE) failed = false }
    // States age without any new message.
    val now = remember(tick / 30, members) { model.now() }
    val problem = remember(tick) { problems() }
    var camera by remember(selected) { mutableStateOf(Camera()) }

    val circle = model.circle?.takeIf { it.id == selected }
    val colorOf = circle?.members.orEmpty().associate { it.personId to it.color }
    val placeColors = circle?.places.orEmpty().associate { it.id to it.color }
    val style = model.styles?.let { if (LocalOwnColors.current.dark) it.dark else it.light }
    val density = LocalDensity.current
    var sheetHeight by remember { mutableStateOf(0.dp) }
    var headHeight by remember { mutableStateOf(0.dp) }
    // The head with a notice or message below it covers the map further down.
    val top = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() } + maxOf(HEAD_HEIGHT, headHeight + HEAD_SPACE)
    // Only somebody with a marker has a card.
    val picked = members.firstOrNull { it.personId == model.picked && marker(it, 0, now, context) != null }
    if (picked != null) BackHandler { model.picked = null }
    val content = style?.let { chosen ->
        val persons = inCircleOrder(members, circle?.members.orEmpty().map { it.personId }, { it.personId }, { it.name })
            .mapNotNull { marker(it, colorOf[it.personId] ?: 0, now, context) }
        val occupied = members.filter { personState(it, now) == PersonState.PLACE }.mapNotNull { it.place }.toSet()
        MapContent(
            chosen,
            persons,
            circle?.places.orEmpty().map {
                MapPlace(it.name, it.color, it.lat, it.lon, it.radius, labelled = it.name !in occupied)
            },
            ways = members.filter { personState(it, now) == PersonState.MOVING }.mapNotNull { member ->
                wayPoints(model.today[member.personId].orEmpty(), model.trails[member.personId].orEmpty())
                    .takeIf { it.isNotEmpty() }
                    ?.let { MapWay(colorOf[member.personId] ?: 0, it) }
            },
            covered = Covered(top.value.roundToInt(), ceil(sheetHeight.value).toInt()),
            picked = picked?.personId,
            pick = { model.picked = it },
            fresh = (mode == LiveMode.LIVE || mode == LiveMode.POLLING) && circle != null,
            offline = mode == LiveMode.OFFLINE,
        )
    }
    val sheet = model.circles?.isEmpty() == true || members.isNotEmpty()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // With large text the map needs more of the screen, or the words on it find no room.
        val sheetMost = maxHeight * if (density.fontScale >= 1.5f) 0.38f else 0.5f
        if (content != null && !failed) {
            map(content, camera, { failed = true }, Modifier.fillMaxSize())
        } else if (failed || model.stylesAsked) {
            Text(
                stringResource(R.string.map_unavailable),
                Modifier.align(Alignment.Center).padding(16.dp),
                color = LocalOwnColors.current.leise,
            )
        }
        Column(
            Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .onSizeChanged { headHeight = with(density) { it.height.toDp() } },
            Arrangement.spacedBy(8.dp),
        ) {
            Head(model, selected, mode, asOf)
            problem.firstOrNull()?.let {
                Notice(
                    stringResource(it.text),
                    text = if (problem.size > 1) stringResource(R.string.more_problems, problem.size - 1) else null,
                    onClick = openStatus,
                )
            }
            if (model.message != null) {
                Surface(
                    Modifier.testTag("mapMessage"),
                    shape = MaterialTheme.shapes.medium,
                    color = LocalOwnColors.current.flaeche,
                    shadowElevation = 2.dp,
                ) {
                    Box(Modifier.padding(12.dp)) { Message(model, signIn) }
                }
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.End,
        ) {
            if (content != null && !failed && picked == null) {
                RoundButton(
                    R.drawable.ic_all,
                    stringResource(R.string.show_all),
                    Modifier.padding(end = 16.dp, bottom = 24.dp),
                    size = 52.dp,
                    floating = true,
                ) { camera = Camera(camera.request + 1) }
            }
            if (picked != null) {
                val id = picked.personId
                PersonCard(
                    picked,
                    colorOf[id] ?: 0,
                    now,
                    // The history of others only with their consent.
                    history = id == model.self || circle?.members?.any { it.personId == id && it.history } == true,
                    close = { model.picked = null },
                    openDay = { openDay(id) },
                    createHere = { createHere(picked) },
                    modifier = Modifier
                        .heightIn(max = this@BoxWithConstraints.maxHeight * 0.7f)
                        .onSizeChanged { sheetHeight = with(density) { it.height.toDp() } },
                )
            } else if (sheet) {
                Surface(
                    Modifier
                        .fillMaxWidth()
                        // Only as high as what it holds, and never more than its share of the screen.
                        .heightIn(max = sheetMost)
                        .onSizeChanged { sheetHeight = with(density) { it.height.toDp() } }
                        .testTag("peopleSheet"),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = LocalOwnColors.current.flaeche,
                    shadowElevation = 8.dp,
                ) {
                    LazyColumn(
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp),
                    ) {
                        if (model.circles?.isEmpty() == true) {
                            item {
                                Column {
                                    Text(stringResource(R.string.no_circle))
                                    TextButton(openCircle) { Text(stringResource(R.string.create_circle)) }
                                }
                            }
                        }
                        if (members.isNotEmpty()) {
                            item {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text(
                                        stringResource(R.string.today),
                                        Modifier.alignByBaseline(),
                                        style = OwnType.abschnitt.copy(fontSize = 15.sp, lineHeight = 20.sp),
                                    )
                                    Text(
                                        stringResource(R.string.tap_for_day),
                                        Modifier.alignByBaseline(),
                                        style = OwnType.klein.copy(fontWeight = FontWeight.Normal),
                                        color = LocalOwnColors.current.leise,
                                    )
                                }
                            }
                        }
                        members.forEachIndexed { index, member ->
                            item(member.personId) {
                                if (index > 0) CardLine(Modifier.testTag("personLine"))
                                PersonRow(
                                    member,
                                    colorOf[member.personId] ?: 0,
                                    now,
                                    dayParts(model.today[member.personId].orEmpty(), ZoneId.systemDefault()),
                                    placeColors,
                                ) { openDay(member.personId) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What the head takes of the map, with the space around it. */
private val HEAD_HEIGHT = 72.dp

/** Added to the height of what stands at the top: the 20 dp above it and 4 dp below. */
private val HEAD_SPACE = 24.dp

private fun marker(member: MemberState, color: Int, now: Long, context: android.content.Context): MapPerson? {
    val state = personState(member, now)
    val lat = member.latitude
    val lon = member.longitude
    // Without sharing there is neither map marker nor position.
    if (state == PersonState.OFF || lat == null || lon == null) return null
    return MapPerson(
        member.personId,
        member.name,
        color,
        state,
        lat,
        lon,
        member.accuracy,
        member.heading?.toFloat(),
        "${member.name}, ${statusText(context, member, now)}",
        caption(context, member, now),
    )
}

/** The words under a marker: the place, that the person is on the way, or since when nothing came. */
private fun caption(context: android.content.Context, member: MemberState, now: Long): String =
    when (personState(member, now)) {
        PersonState.PLACE -> member.place.orEmpty()
        PersonState.MOVING -> context.getString(R.string.marker_moving)
        PersonState.STALE -> member.lastSeen
            ?.let { context.getString(R.string.marker_stale, sinceText(context, it, now, ZoneId.systemDefault())) }
            .orEmpty()
        PersonState.OFF -> ""
    }

/** The circle in a field on the left, and in one of its own how current the map is. */
@Composable
private fun Head(model: MapViewModel, selected: String?, mode: LiveMode, asOf: Long?) {
    val circles = model.circles.orEmpty()
    val name = circles.find { it.id == selected }?.name ?: return
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val colors = LocalOwnColors.current
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Surface(
                onClick = { open = true },
                // With a single circle there is nothing to choose.
                enabled = circles.size > 1,
                modifier = Modifier.testTag("circleField"),
                shape = CircleShape,
                color = colors.flaeche,
                shadowElevation = 4.dp,
            ) {
                Row(
                    Modifier.heightIn(min = 48.dp).padding(start = 18.dp, end = 16.dp),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    Text(
                        name,
                        Modifier.weight(1f, fill = false),
                        style = OwnType.abschnitt.copy(fontSize = 17.sp, lineHeight = 22.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(18.dp))
                }
            }
            DropdownMenu(open, { open = false }) {
                circles.forEach {
                    DropdownMenuItem({ Text(it.name) }, {
                        open = false
                        model.select(it.id)
                    })
                }
            }
        }
        Surface(Modifier.testTag("connectionField"), shape = CircleShape, color = colors.flaeche, shadowElevation = 4.dp) {
            Row(
                Modifier.widthIn(max = 200.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                Arrangement.spacedBy(7.dp),
                Alignment.CenterVertically,
            ) {
                if (mode == LiveMode.LIVE) Box(Modifier.size(8.dp).background(colors.an, CircleShape).testTag("liveDot"))
                Text(
                    when (mode) {
                        LiveMode.CONNECTING -> stringResource(R.string.loading)
                        LiveMode.LIVE -> stringResource(R.string.mode_live)
                        LiveMode.POLLING -> stringResource(R.string.mode_polling)
                        LiveMode.OFFLINE -> asOf
                            ?.let { stringResource(R.string.mode_offline_since, clockText(context, it)) }
                            ?: stringResource(R.string.mode_offline)
                    },
                    style = OwnType.klein.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonRow(
    member: MemberState,
    color: Int,
    now: Long,
    day: List<DayPart>,
    places: Map<String, Int>,
    open: () -> Unit,
) {
    val context = LocalContext.current
    val status = statusText(context, member, now)
    val state = personState(member, now)
    // Of somebody not heard of, how long ago is said below; what counts is the battery left then.
    val report = if (state == PersonState.STALE) {
        member.battery?.let { stringResource(R.string.battery_last, it) }.orEmpty()
    } else {
        listOfNotNull(member.lastSeen?.let { ageText(now - it) }, member.battery?.let { "$it %" }).joinToString(" · ")
    }
    val small = OwnType.klein.copy(fontWeight = FontWeight.Normal)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(vertical = 12.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        PersonRing(member.name, color, state, "${member.name}, $status", heading = member.heading?.toFloat())
        Column(Modifier.weight(1f)) {
            // Below the name if there is no room beside it, as with large text.
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(
                    member.name,
                    style = small.copy(fontWeight = FontWeight.SemiBold),
                    color = LocalOwnColors.current.leise,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(report, style = small, color = LocalOwnColors.current.leise)
            }
            Text(status, style = OwnType.abschnitt.copy(lineHeight = 25.sp, letterSpacing = (-0.01).em))
            if (day.isNotEmpty()) DayBar(day, color, places, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
internal fun ageText(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> stringResource(R.string.age_now)
        minutes < 60 -> stringResource(R.string.age_minutes, minutes.toInt())
        minutes < 24 * 60 -> stringResource(R.string.age_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.age_days, (minutes / (24 * 60)).toInt())
    }
}
