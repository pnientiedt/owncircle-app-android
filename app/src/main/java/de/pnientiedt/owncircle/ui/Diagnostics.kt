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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.service.LogEntry
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.PageHeader
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The last events with time, GPS mode and number of places; never network names or positions. */
@Composable
fun DiagnosticsScreen(back: () -> Unit) {
    val entries = rememberEvents()
    PageList {
        item("head") {
            Box(Modifier.padding(bottom = 12.dp)) { PageHeader(stringResource(R.string.diagnostics), back = back) }
        }
        if (entries.isEmpty()) {
            item("empty") {
                Card { Text(stringResource(R.string.diagnostics_empty), Modifier.padding(vertical = 14.dp), style = OwnType.text) }
            }
        }
        itemsIndexed(entries) { index, entry -> Event(entry, first = index == 0, last = index == entries.lastIndex) }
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
