package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.status.DeviceState
import de.pnientiedt.owncircle.status.StatusProblem
import de.pnientiedt.owncircle.status.problems
import de.pnientiedt.owncircle.tracking.Gps
import de.pnientiedt.owncircle.tracking.Place

data class Status(
    val sharing: Boolean,
    /** Time of the last report the backend confirmed, 0 if there is none. */
    val lastConfirmed: Long,
    val places: List<String>,
    val queued: Int,
    val problems: List<StatusProblem>,
    /** The smallest of the current places, for its symbol and colour. */
    val place: Place? = null,
    /** The connected Wi-Fi proves the place. */
    val byWifi: Boolean = false,
    val gpsOn: Boolean = false,
)

/** Needs no sign in, except to register a blocked device again. */
class StatusViewModel(
    private val stateStore: StateStore,
    private val deviceStore: DeviceStore,
    private val queued: () -> Int,
    private val device: () -> DeviceState,
    private val registration: Registration,
    private val onRegistered: () -> Unit = {},
    private val send: () -> Unit = {},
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
                place = state.places.filter { it.id in state.placeIds }.minByOrNull { it.radius },
                byWifi = state.wifiPlaceIds.isNotEmpty(),
                gpsOn = state.gps != Gps.OFF,
            )
        }

    /** Permissions and state change outside of the app's screens. */
    fun refresh() = changed()

    /** What waits is sent now instead of with the next report. */
    fun sendNow() = send()

    suspend fun registerAgain() = attempt {
        registration.ensure()
        // The notification still says that the device is blocked.
        onRegistered()
    }
}
