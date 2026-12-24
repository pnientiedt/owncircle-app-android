package de.pnientiedt.owncircle.service

import de.pnientiedt.owncircle.tracking.Effect

/** Takes the reports of the tracking; they are delivered from there. */
fun interface ReportSink {
    fun add(report: Effect.Report)
}
