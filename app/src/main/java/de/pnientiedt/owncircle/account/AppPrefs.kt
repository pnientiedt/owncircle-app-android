package de.pnientiedt.owncircle.account

import android.content.Context
import androidx.core.content.edit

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

    fun skipped(step: String) = preferences.getBoolean("skip-$step", false)

    fun skip(step: String) = preferences.edit { putBoolean("skip-$step", true) }

    fun clear() = preferences.edit { clear() }
}
