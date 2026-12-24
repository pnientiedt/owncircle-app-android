package de.pnientiedt.owncircle.service

import android.content.Context
import androidx.core.content.edit

data class LogEntry(val at: Long, val text: String)

/** The last events for the debug screen. Entries never contain network names or positions. */
class EventLog(context: Context) {
    private val preferences = context.getSharedPreferences("events", Context.MODE_PRIVATE)

    fun add(at: Long, text: String) {
        val entries = listOf(LogEntry(at, text)) + entries()
        preferences.edit { putString(KEY, entries.take(LIMIT).joinToString("\n") { "${it.at} ${it.text}" }) }
    }

    fun clear() = preferences.edit { clear() }

    /** Newest first. */
    fun entries(): List<LogEntry> = preferences.getString(KEY, null).orEmpty()
        .lineSequence()
        .filter { it.isNotEmpty() }
        .map { LogEntry(it.substringBefore(' ').toLong(), it.substringAfter(' ')) }
        .toList()

    private companion object {
        const val KEY = "entries"
        const val LIMIT = 100
    }
}
