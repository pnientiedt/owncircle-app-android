package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.service.TrackingService
import de.pnientiedt.owncircle.status.ProblemFix
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.status.fixFor
import de.pnientiedt.owncircle.ui.map.ageText
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.IconRow
import de.pnientiedt.owncircle.ui.parts.SharingRing
import de.pnientiedt.owncircle.ui.parts.drawable
import de.pnientiedt.owncircle.ui.theme.Display
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

/** The part of "Me" about sharing: it needs no sign in. */
@Composable
fun StatusScreen(model: StatusViewModel, signIn: (SignInMethod) -> Unit = {}, name: String = "", color: Int = 0) {
    val status = rememberStatus(model)
    PageList(10.dp) { statusItems(model, status, name, color, signIn) }
}

/** The status as it is now, looked at again every second while visible. */
@Composable
fun rememberStatus(model: StatusViewModel): Status {
    val context = LocalContext.current
    val tick = rememberTick()
    val status = remember(tick, model.busy) { model.status }
    val ready = StatusProblem.NO_PRECISE_LOCATION !in status.problems &&
        StatusProblem.NO_BACKGROUND_LOCATION !in status.problems
    val activity = StatusProblem.NO_ACTIVITY_PERMISSION !in status.problems

    // Sharing that is on but lost its service (force stop) comes back when the app is opened.
    // The service also has to hear of a new permission to register motion detection again.
    LaunchedEffect(ready, activity) { if (ready && model.status.sharing) TrackingService.start(context) }

    return status
}

/** Whether sharing is on, where one is, and what is in the way. */
fun LazyListScope.statusItems(
    model: StatusViewModel,
    status: Status,
    name: String,
    color: Int,
    signIn: (SignInMethod) -> Unit,
) {
    item("sharing") { SharingCard(status, name, color) }
    item("now") {
        Card {
            CurrentPlace(status)
            CardLine()
            if (status.problems.isEmpty() && status.queued == 0) {
                IconRow(
                    stringResource(R.string.all_fine),
                    R.drawable.ic_phone,
                    LocalOwnColors.current.text,
                    detail = stringResource(R.string.all_fine_detail),
                )
            }
            status.problems.forEachIndexed { index, problem ->
                if (index > 0) CardLine()
                ProblemRow(stringResource(problem.text)) { Fix(model, status, problem) }
            }
            if (status.queued > 0) {
                if (status.problems.isNotEmpty()) CardLine()
                ProblemRow(
                    pluralStringResource(R.plurals.status_waiting, status.queued, status.queued),
                    stringResource(R.string.waiting_detail),
                ) {
                    Button(model::sendNow, Modifier.testTag("send")) { Text(stringResource(R.string.send_now)) }
                }
            }
        }
    }
    if (model.message != null) item("status-message") { NoticeMessage(model, signIn) }
}

/** The card in one's own colour, grey while not sharing; the whole card is the switch. */
@Composable
private fun SharingCard(status: Status, name: String, color: Int) {
    val context = LocalContext.current
    val colors = LocalOwnColors.current
    val ready = StatusProblem.NO_PRECISE_LOCATION !in status.problems &&
        StatusProblem.NO_BACKGROUND_LOCATION !in status.problems
    val enabled = ready || status.sharing
    val ground = if (status.sharing) colors.person(color) else colors.leise
    val white = colors.aufPerson
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(ground)
            .toggleable(status.sharing, enabled, Role.Switch) {
                if (it) TrackingService.start(context) else TrackingService.stop(context)
            }
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SharingRing(name, ground, status.sharing)
            // Larger than the switch of a row, and in white on the colour.
            Box(
                Modifier.size(68.dp, 40.dp).background(white.copy(alpha = 0.35f), CircleShape).padding(3.dp),
                contentAlignment = if (status.sharing) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(Modifier.size(34.dp).background(white.copy(alpha = if (enabled) 1f else 0.5f), CircleShape))
            }
        }
        Column {
            Text(
                stringResource(if (status.sharing) R.string.sharing_on else R.string.sharing_off),
                color = white,
                fontFamily = Display,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                lineHeight = 1.35.em,
                letterSpacing = (-0.02).em,
            )
            val detail = when {
                !status.sharing -> stringResource(R.string.sharing_off_detail)
                status.lastConfirmed == 0L -> stringResource(R.string.status_never_confirmed)
                else -> stringResource(
                    R.string.sharing_last,
                    ageText((System.currentTimeMillis() - status.lastConfirmed).coerceAtLeast(0)),
                )
            }
            Text(detail, color = white, style = OwnType.text.copy(lineHeight = 1.35.em))
        }
    }
}

/** Where one is and how that is known. */
@Composable
private fun CurrentPlace(status: Status) {
    val colors = LocalOwnColors.current
    val place = status.place
    IconRow(
        if (place == null) stringResource(R.string.status_no_place) else status.places.joinToString(),
        PlaceIcon.of(place?.icon, place?.home == true).drawable,
        if (place == null) colors.veraltet else colors.place(place.color),
        detail = stringResource(
            when {
                !status.sharing -> R.string.detected_nothing
                status.byWifi -> R.string.detected_wifi
                place != null -> R.string.detected_gps
                status.gpsOn -> R.string.detected_searching
                else -> R.string.detected_resting
            },
        ),
    )
}

/** Something in the way, with what to do about it below the words. */
@Composable
private fun ProblemRow(title: String, detail: String? = null, fix: @Composable () -> Unit) {
    val colors = LocalOwnColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(40.dp).background(colors.gefahr, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_phone), null, Modifier.size(20.dp), tint = colors.aufPerson)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = OwnType.text.copy(fontWeight = FontWeight.SemiBold))
            if (detail != null) {
                Text(detail, style = OwnType.klein.copy(fontWeight = FontWeight.Normal), color = colors.leise)
            }
            fix()
        }
    }
}

@Composable
private fun Fix(model: StatusViewModel, status: Status, problem: StatusProblem) {
    val context = LocalContext.current
    val tag = Modifier.testTag("fix-$problem")
    when (val fix = fixFor(problem)) {
        // Android only offers "all the time" after the location itself was granted.
        is ProblemFix.Permission -> PermissionButton(
            fix.permissions,
            tag,
            enabled = problem != StatusProblem.NO_BACKGROUND_LOCATION ||
                StatusProblem.NO_PRECISE_LOCATION !in status.problems,
        )
        is ProblemFix.Open -> Button({ context.openSettings(fix.action) }, tag) {
            Text(stringResource(R.string.open_settings))
        }
        ProblemFix.RegisterAgain -> Button({ model.act { model.registerAgain() } }, tag) {
            Text(stringResource(R.string.register_again))
        }
    }
}
