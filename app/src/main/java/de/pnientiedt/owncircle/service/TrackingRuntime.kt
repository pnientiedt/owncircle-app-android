package de.pnientiedt.owncircle.service

import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.TrackingEngine
import de.pnientiedt.owncircle.tracking.TrackingState

/** Connects the engine to the stored state and hands out its orders. Not thread safe. */
class TrackingRuntime(
    private val store: StateStore,
    private val engine: TrackingEngine,
    private val sink: ReportSink,
    private val execute: (Effect) -> Unit,
    private val observe: (TrackingState, Event, TrackingState, List<Effect>) -> Unit = { _, _, _, _ -> },
) {
    fun dispatch(event: Event) {
        val before = store.load()
        val (state, effects) = engine.handle(before, event)
        store.save(state)
        effects.forEach(::carryOut)
        observe(before, event, state, effects)
    }

    /** Sets up sources, alarm and geofence again in a new process. */
    fun resume() = engine.resume(store.load()).forEach(::carryOut)

    /** Registers the area of a resting device again; Android drops it when location is switched off. */
    fun watchAreaAgain() = engine.resume(store.load()).filterIsInstance<Effect.WatchArea>().forEach(::carryOut)

    private fun carryOut(effect: Effect) {
        if (effect is Effect.Report) sink.add(effect) else execute(effect)
    }
}
