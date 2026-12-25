package de.pnientiedt.owncircle.account

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** An adapter key whose handover has no outcome yet, or failed without the key being revoked. Never the key. */
@Serializable
data class PendingPairing(val circleId: String, val keyId: String, val label: String, val failed: Boolean = false)

/** How far the setup has come. */
class AppPrefs(context: Context) {
    private val preferences = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    var consent: Boolean
        get() = preferences.getBoolean("consent", false)
        set(value) = preferences.edit { putBoolean("consent", value) }

    var inCircle: Boolean
        get() = preferences.getBoolean("inCircle", false)
        set(value) = preferences.edit { putBoolean("inCircle", value) }

    var onboarded: Boolean
        get() = preferences.getBoolean("onboarded", false)
        set(value) = preferences.edit { putBoolean("onboarded", value) }

    /** Whether the person chose their name; null as long as the backend has not said. */
    var nameChosen: Boolean?
        get() = if (preferences.contains("nameChosen")) preferences.getBoolean("nameChosen", false) else null
        set(value) = preferences.edit {
            if (value == null) remove("nameChosen") else putBoolean("nameChosen", value)
        }

    /** "Later" was the answer to the one question an account set up before gets. */
    var nameDeferred: Boolean
        get() = preferences.getBoolean("nameDeferred", false)
        set(value) = preferences.edit { putBoolean("nameDeferred", value) }

    fun skipped(step: String) = preferences.getBoolean("skip-$step", false)

    fun skip(step: String) = preferences.edit { putBoolean("skip-$step", true) }

    fun pendingPairings(): List<PendingPairing> = preferences.getStringSet("pairings", emptySet()).orEmpty()
        .map { Json.decodeFromString<PendingPairing>(it) }
        .sortedBy { it.label }

    /** Written at once: it has to be there if the process ends during the handover. */
    fun savePairing(pairing: PendingPairing) =
        savePairings(pendingPairings().filter { it.keyId != pairing.keyId } + pairing)

    fun removePairing(keyId: String) = savePairings(pendingPairings().filter { it.keyId != keyId })

    private fun savePairings(pairings: List<PendingPairing>) = preferences.edit(commit = true) {
        putStringSet("pairings", pairings.map { Json.encodeToString(it) }.toSet())
    }

    fun clear() = preferences.edit { clear() }
}
