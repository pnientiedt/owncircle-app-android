package de.pnientiedt.owncircle.service

import android.content.Context
import androidx.core.content.edit
import de.pnientiedt.owncircle.tracking.Effect

fun interface ReportSink {
    fun add(report: Effect.Report)
}

/** Stands in until reports are queued and sent: it only counts them. */
class CountingReportSink(context: Context) : ReportSink {
    private val preferences = context.getSharedPreferences("reports", Context.MODE_PRIVATE)

    override fun add(report: Effect.Report) = preferences.edit { putInt(KEY, count() + 1) }

    fun count(): Int = preferences.getInt(KEY, 0)

    private companion object {
        const val KEY = "count"
    }
}
