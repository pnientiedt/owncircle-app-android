package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.status.DeviceState
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.status.problems

data class Status(
    val sharing: Boolean,
    /** Time of the last report the backend confirmed, 0 if there is none. */
    val lastConfirmed: Long,
    val places: List<String>,
    val queued: Int,
    val problems: List<StatusProblem>,
)

/** Needs no sign in, except to register a blocked device again. */
class StatusViewModel(
    private val stateStore: StateStore,
    private val deviceStore: DeviceStore,
    private val queued: () -> Int,
    private val device: () -> DeviceState,
    private val registration: Registration,
    private val onRegistered: () -> Unit = {},
) : ScreenModel() {
    val status: Status
        get() {
            revision
            val state = stateStore.load()
            return Status(
                sharing = state.sharing,
                lastConfirmed = deviceStore.lastConfirmed,
                places = state.places.filter { it.id in state.placeIds }.map { it.name }.distinct(),
                queued = queued(),
                problems = problems(device(), deviceStore.blocked),
            )
        }

    /** Permissions and state change outside of the app's screens. */
    fun refresh() = changed()

    suspend fun registerAgain() = attempt {
        registration.ensure()
        // The notification still says that the device is blocked.
        onRegistered()
    }
}
