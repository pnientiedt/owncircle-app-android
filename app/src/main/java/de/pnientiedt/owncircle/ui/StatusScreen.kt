package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.ui.parts.OwnSwitch
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.service.TrackingService
import de.pnientiedt.owncircle.status.ProblemFix
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.status.fixFor
import java.text.DateFormat
import java.util.Date

@Composable
fun StatusScreen(model: StatusViewModel, signIn: (SignInMethod) -> Unit = {}) {
    val status = rememberStatus(model)
    ScreenList { statusItems(model, status, signIn) }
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

/** Whether sharing is on, what the server has, and what is in the way. */
fun LazyListScope.statusItems(model: StatusViewModel, status: Status, signIn: (SignInMethod) -> Unit) {
        item {
            val context = LocalContext.current
            val ready = StatusProblem.NO_PRECISE_LOCATION !in status.problems &&
                StatusProblem.NO_BACKGROUND_LOCATION !in status.problems
            val enabled = ready || status.sharing
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(status.sharing, enabled, Role.Switch) {
                    if (it) TrackingService.start(context) else TrackingService.stop(context)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.share_location), Modifier.weight(1f))
                OwnSwitch(status.sharing, enabled)
            }
        }
        item {
            Text(
                if (status.lastConfirmed == 0L) {
                    stringResource(R.string.status_never_confirmed)
                } else {
                    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
                        .format(Date(status.lastConfirmed))
                    stringResource(R.string.status_last_confirmed, time)
                },
            )
        }
        item {
            Text(
                if (status.places.isEmpty()) {
                    stringResource(R.string.status_no_place)
                } else {
                    stringResource(R.string.status_place, status.places.joinToString())
                },
            )
        }
        item { Text(stringResource(R.string.status_queued, status.queued)) }
        if (status.problems.isNotEmpty()) {
            item { HorizontalDivider() }
            item { Title(R.string.status_problems) }
        }
        status.problems.forEach { problem ->
            item(problem) {
                val context = LocalContext.current
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(problem.text), Modifier.weight(1f))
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
            }
        }
        item { Message(model, signIn) }
}
