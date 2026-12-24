package de.pnientiedt.owncircle.service

import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.TrackingEngine

/** Connects the engine to the stored state and hands out its orders. Not thread safe. */
class TrackingRuntime(
    private val store: StateStore,
    private val engine: TrackingEngine,
    private val sink: ReportSink,
    private val execute: (Effect) -> Unit,
) {
    fun dispatch(event: Event) {
        val (state, effects) = engine.handle(store.load(), event)
        store.save(state)
        effects.forEach(::carryOut)
    }

    /** Sets up sources, alarm and geofence again in a new process. */
    fun resume() = engine.resume(store.load()).forEach(::carryOut)

    private fun carryOut(effect: Effect) {
        if (effect is Effect.Report) sink.add(effect) else execute(effect)
    }
}
