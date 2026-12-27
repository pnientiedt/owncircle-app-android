package de.pnientiedt.owncircle.ui

import android.content.Context
import androidx.compose.foundation.layout.padding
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
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The last events with time, GPS mode and number of places; never network names or positions. */
@Composable
fun DiagnosticsScreen(back: () -> Unit) {
    val entries = rememberEvents()
    PageList(12.dp) {
        item("head") { PageHeader(stringResource(R.string.diagnostics), back = back) }
        item("events") {
            Card {
                if (entries.isEmpty()) {
                    Text(stringResource(R.string.diagnostics_empty), Modifier.padding(vertical = 14.dp), style = OwnType.text)
                }
                entries.forEachIndexed { index, entry ->
                    if (index > 0) CardLine()
                    val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(entry.at))
                    Text("$time  ${entry.text}", Modifier.padding(vertical = 8.dp), style = OwnType.klein)
                }
            }
        }
    }
}

@Composable
fun rememberEvents(context: Context = LocalContext.current): List<LogEntry> {
    val tick = rememberTick()
    return remember(tick) { EventLog(context).entries() }
}
