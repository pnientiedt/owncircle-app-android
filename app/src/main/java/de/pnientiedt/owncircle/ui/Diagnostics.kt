package de.pnientiedt.owncircle.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.diagnosis.SendResult
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.service.LogEntry
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.DialogButton
import de.pnientiedt.owncircle.ui.parts.DialogCancel
import de.pnientiedt.owncircle.ui.parts.OwnDialog
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.parts.SwitchRow
import de.pnientiedt.owncircle.ui.parts.PageHeader
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The recording for troubleshooting and the last events with time, GPS mode and number of places; the
 * events never hold network names or positions.
 */
@Composable
fun DiagnosticsScreen(send: (suspend () -> SendResult)? = null, back: () -> Unit) {
    val entries = rememberEvents()
    val graph = AppGraph.get(LocalContext.current)
    PageList {
        item("head") {
            Box(Modifier.padding(bottom = 12.dp)) { PageHeader(stringResource(R.string.diagnostics), back = back) }
        }
        item("record") {
            Box(Modifier.padding(bottom = 12.dp)) { Recording(graph, send ?: graph.diagnosisUpload::send) }
        }
        if (entries.isEmpty()) {
            item("empty") {
                Card { Text(stringResource(R.string.diagnostics_empty), Modifier.padding(vertical = 14.dp), style = OwnType.text) }
            }
        }
        itemsIndexed(entries) { index, entry -> Event(entry, first = index == 0, last = index == entries.lastIndex) }
    }
}

/** The switch for the recording that can be sent for troubleshooting, and what waits of it. */
@Composable
private fun Recording(graph: AppGraph, send: suspend () -> SendResult) {
    val diagnosis = graph.diagnosis
    val tick = rememberTick()
    var changes by remember { mutableIntStateOf(0) }
    val (until, ended, waiting) = remember(tick, changes) {
        Triple(diagnosis.until, diagnosis.endedByItself, diagnosis.pendingBytes())
    }
    var asking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SendResult?>(null) }
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    fun at(time: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(time))

    if (asking) {
        OwnDialog(
            dismiss = { asking = false },
            confirm = {
                DialogButton(stringResource(R.string.recording_start)) {
                    diagnosis.start()
                    result = null
                    changes++
                    asking = false
                }
            },
            cancel = { DialogCancel(stringResource(R.string.cancel)) { asking = false } },
        ) { Text(stringResource(R.string.recording_ask)) }
    }
    Card {
        SwitchRow(
            stringResource(R.string.recording),
            stringResource(R.string.recording_hint),
            until != null,
        ) { on ->
            if (on) {
                asking = true
            } else {
                diagnosis.stop()
                graph.sendDiagnosis(networkChanged = true)
                changes++
            }
        }
        val line = Modifier.padding(bottom = 10.dp)
        if (until != null) Text(stringResource(R.string.recording_until, at(until)), line, style = OwnType.klein)
        if (ended != null) Text(stringResource(R.string.recording_ended, at(ended)), line, style = OwnType.klein)
        if (waiting > 0) {
            val kilobytes = ((waiting + 999) / 1000).toInt()
            Text(stringResource(R.string.recording_waiting, kilobytes), line, style = OwnType.klein)
        }
        // Stays once tapped and while recording, also with nothing waiting: it must not vanish under the focus.
        if (until != null || waiting > 0 || result != null) {
            // Not disabled while it sends, which would take the focus away; a second tap does nothing.
            SideButton(stringResource(R.string.recording_send), line) {
                if (sending) return@SideButton
                sending = true
                result = null
                scope.launch {
                    result = send()
                    sending = false
                    changes++
                }
            }
        }
        // Read out by a screen reader as soon as it is there.
        result?.let {
            Text(
                stringResource(
                    when (it) {
                        SendResult.SENT -> R.string.recording_sent
                        SendResult.NOTHING -> R.string.recording_nothing
                        SendResult.OFFLINE -> R.string.recording_offline
                        SendResult.LIMIT -> R.string.recording_limit
                        SendResult.FAILED -> R.string.recording_failed
                        SendResult.NOT_REGISTERED -> R.string.recording_not_registered
                    },
                ),
                line.semantics { liveRegion = LiveRegionMode.Polite },
                style = OwnType.klein,
            )
        }
    }
}

/** A line of the one card all events form; each is its own item, so that only those in sight are built. */
@Composable
private fun Event(entry: LogEntry, first: Boolean, last: Boolean) {
    val round = MaterialTheme.shapes.large
    val straight = CornerSize(0.dp)
    Surface(
        Modifier.fillMaxWidth(),
        shape = round.copy(
            topStart = if (first) round.topStart else straight,
            topEnd = if (first) round.topEnd else straight,
            bottomStart = if (last) round.bottomStart else straight,
            bottomEnd = if (last) round.bottomEnd else straight,
        ),
        color = LocalOwnColors.current.flaeche,
    ) {
        Column(Modifier.padding(horizontal = 16.dp).padding(top = if (first) 2.dp else 0.dp, bottom = if (last) 2.dp else 0.dp)) {
            if (!first) CardLine()
            val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(entry.at))
            Text("$time  ${entry.text}", Modifier.padding(vertical = 8.dp), style = OwnType.klein)
        }
    }
}

@Composable
fun rememberEvents(context: Context = LocalContext.current): List<LogEntry> {
    val tick = rememberTick()
    return remember(tick) { EventLog(context).entries() }
}
