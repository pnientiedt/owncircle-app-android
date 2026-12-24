package de.pnientiedt.owncircle.ui

import android.content.Context
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.service.LogEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The last events with time, GPS mode and number of places; never network names or positions. */
fun LazyListScope.diagnostics(entries: List<LogEntry>) {
    item { Title(R.string.diagnostics) }
    items(entries.size) { index ->
        val entry = entries[index]
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(entry.at))
        Text("$time  ${entry.text}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun rememberEvents(context: Context = LocalContext.current): List<LogEntry> {
    val tick = rememberTick()
    return remember(tick) { EventLog(context).entries() }
}

@Composable
fun Diagnostics() {
    val entries = rememberEvents()
    ScreenList { diagnostics(entries) }
}
