package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Muted
import de.pnientiedt.owncircle.api.NotificationSettings
import de.pnientiedt.owncircle.tracking.Place

/** Somebody else and the places of the circles one shares with them. */
data class NotifyPerson(val id: String, val name: String, val color: Int, val places: List<Place>)

class NotificationsViewModel(private val backend: Backend) : ScreenModel() {
    var settings by mutableStateOf<NotificationSettings?>(null)
        private set
    var people by mutableStateOf(emptyList<NotifyPerson>())
        private set

    suspend fun load() = attempt {
        val me = backend.me()
        val found = LinkedHashMap<String, NotifyPerson>()
        me.circles.forEach { ref ->
            val circle = backend.circle(ref.id)
            circle.members.filter { it.personId != me.personId }.forEach { member ->
                val known = found[member.personId]
                val places = (known?.places.orEmpty() + circle.places).distinctBy { it.id }
                found[member.personId] = NotifyPerson(member.personId, member.name, known?.color ?: member.color, places)
            }
        }
        val loaded = backend.notifications()
        people = found.values.toList()
        settings = loaded
    }

    suspend fun setEnabled(enabled: Boolean) = save { it.copy(enabled = enabled) }

    suspend fun toggle(personId: String, placeId: String, on: String) = save {
        val entry = Muted(personId, placeId, on)
        it.copy(muted = if (entry in it.muted) it.muted - entry else it.muted + entry)
    }

    /** Shown at once; back to what was if it cannot be saved. */
    private suspend fun save(change: (NotificationSettings) -> NotificationSettings) {
        val before = settings ?: return
        if (busy) return
        val wanted = change(before)
        settings = wanted
        var saved = false
        try {
            attempt {
                settings = backend.saveNotifications(wanted)
                saved = true
            }
        } finally {
            if (!saved) settings = before
        }
    }
}
