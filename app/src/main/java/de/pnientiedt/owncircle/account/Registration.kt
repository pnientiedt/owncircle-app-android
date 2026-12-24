package de.pnientiedt.owncircle.account

import de.pnientiedt.owncircle.api.Backend
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Gets this phone its own key, once. */
class Registration(
    private val backend: Backend,
    private val store: DeviceStore,
    private val label: String,
    private val onRegistered: () -> Unit = {},
) {
    /** Runs [block] once a running registration is through; none starts until it returns. */
    suspend fun <T> held(block: suspend () -> T): T = running.withLock { block() }

    /** Registers if there is no key yet, or only one the backend refuses. */
    suspend fun ensure() = running.withLock {
        if (store.key != null && !store.blocked) return@withLock
        val key = backend.createDevice(label.take(50).ifBlank { "Android" })
        store.saveKey(key.keyId, key.key)
        onRegistered()
    }

    private companion object {
        val running = Mutex()
    }
}
