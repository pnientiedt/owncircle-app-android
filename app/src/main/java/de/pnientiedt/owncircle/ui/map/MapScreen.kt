package de.pnientiedt.owncircle.ui.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.rememberTick
import de.pnientiedt.owncircle.ui.statusText
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.time.ZoneId

/** The live map with the persons of the circle below it. */
@Composable
fun MapScreen(
    model: MapViewModel,
    problems: () -> List<StatusProblem>,
    openStatus: () -> Unit,
    openCircle: () -> Unit,
    signIn: (SignInMethod) -> Unit = {},
    openDay: (String) -> Unit = {},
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
    val content = style?.let {
        MapContent(
            it,
            members.mapNotNull { member -> marker(member, colorOf[member.personId] ?: 0, now, context) },
            circle?.places.orEmpty().map { place -> MapPlace(place.name, place.color, place.lat, place.lon, place.radius) },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1.1f).fillMaxWidth()) {
            if (content != null && !failed) {
                map(content, camera, { failed = true }, Modifier.fillMaxSize())
            } else if (failed || model.stylesAsked) {
                Text(
                    stringResource(R.string.map_unavailable),
                    Modifier.align(Alignment.Center).padding(16.dp),
                    color = LocalOwnColors.current.leise,
                )
            }
            Column(Modifier.align(Alignment.TopStart).padding(12.dp), Arrangement.spacedBy(8.dp)) {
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
            if (content != null && !failed) {
                Surface(
                    Modifier.align(Alignment.BottomEnd).padding(12.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = LocalOwnColors.current.flaeche,
                    shadowElevation = 2.dp,
                ) {
                    IconButton({ camera = Camera(camera.request + 1) }, Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_all), stringResource(R.string.show_all))
                    }
                }
            }
        }
        Surface(Modifier.weight(1f).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = LocalOwnColors.current.flaeche) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(stringResource(R.string.today), style = OwnType.abschnitt)
                            Text(
                                stringResource(R.string.tap_for_day),
                                style = OwnType.klein,
                                color = LocalOwnColors.current.leise,
                            )
                        }
                    }
                }
                members.forEach { member ->
                    item(member.personId) {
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
    )
}

/** The circle, to choose if there are several, and how current the map is. */
@Composable
private fun Head(model: MapViewModel, selected: String?, mode: LiveMode, asOf: Long?) {
    val circles = model.circles.orEmpty()
    val name = circles.find { it.id == selected }?.name ?: return
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Surface(shape = MaterialTheme.shapes.extraLarge, color = LocalOwnColors.current.flaeche, shadowElevation = 2.dp) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                TextButton({ open = true }, enabled = circles.size > 1) {
                    Text(if (circles.size > 1) "$name ▾" else name, color = LocalOwnColors.current.text)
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
            Text(
                when (mode) {
                    LiveMode.LIVE -> stringResource(R.string.mode_live)
                    LiveMode.POLLING -> stringResource(R.string.mode_polling)
                    LiveMode.OFFLINE -> asOf
                        ?.let { stringResource(R.string.mode_offline_since, clockText(context, it)) }
                        ?: stringResource(R.string.mode_offline)
                },
                Modifier.padding(end = 12.dp),
                style = OwnType.klein,
                color = LocalOwnColors.current.leise,
            )
        }
    }
}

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
    val age = member.lastSeen?.let { ageText(now - it) }
    val battery = member.battery?.let { "$it %" }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PersonRing(
            member.name,
            color,
            personState(member, now),
            "${member.name}, $status",
            heading = member.heading?.toFloat(),
        )
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(member.name, Modifier.weight(1f), style = OwnType.zeile, maxLines = 1)
                Text(
                    listOfNotNull(age, battery).joinToString(" · "),
                    style = OwnType.klein,
                    color = LocalOwnColors.current.leise,
                )
            }
            Text(status, style = OwnType.klein)
            if (day.isNotEmpty()) DayBar(day, color, places)
        }
    }
}

@Composable
private fun ageText(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> stringResource(R.string.age_now)
        minutes < 60 -> stringResource(R.string.age_minutes, minutes.toInt())
        minutes < 24 * 60 -> stringResource(R.string.age_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.age_days, (minutes / (24 * 60)).toInt())
    }
}
