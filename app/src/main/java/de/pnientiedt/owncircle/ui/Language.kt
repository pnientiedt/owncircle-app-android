package de.pnientiedt.owncircle.ui

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import java.util.Locale

private val LANGUAGES = setOf("de", "en")

/**
 * German or English. From Android 13 the choice is the system's language setting of this app, before
 * that it is kept here and the app brings its own context.
 */
class Language(private val context: Context) {
    private val preferences = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    /** What was chosen; null while the phone decides. */
    val chosen: String?
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager().applicationLocales.let { if (it.isEmpty) null else it[0].language }
        } else {
            preferences.getString(CHOSEN, null)
        }

    /** The language the app shows: the chosen one, else the first of the phone that there is, else English. */
    val current: String
        get() = chosen?.takeIf { it in LANGUAGES } ?: Resources.getSystem().configuration.locales.let { list ->
            (0 until list.size()).map { list[it].language }.firstOrNull { it in LANGUAGES } ?: "en"
        }

    fun choose(tag: String) {
        preferences.edit { putString(CHOSEN, tag) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager().applicationLocales = LocaleList.forLanguageTags(tag)
        }
    }

    /** [base] in the chosen language; from Android 13 the system has done that already. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = preferences.getString(CHOSEN, null) ?: return base
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return base.createConfigurationContext(configuration)
    }

    /** The first preselection is over: the server is not asked again. */
    var settled: Boolean
        get() = preferences.getBoolean("settled", false)
        set(value) = preferences.edit { putBoolean("settled", value) }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun manager() = context.getSystemService(LocaleManager::class.java)

    private companion object {
        const val CHOSEN = "chosen"
    }
}

/**
 * Before the first sign in the language is preselected once by the country of the IP address. Without
 * an answer the phone's language stays and the next start asks again.
 */
class LocalePreselect(
    private val context: Context,
    private val language: Language,
    private val signedIn: () -> Boolean,
    /** "de", "en" or null if unknown; fails without network. */
    private val fetch: suspend () -> String?,
) {
    suspend fun run() {
        if (language.settled || language.chosen != null) return
        // Also after an update from a version without this: the language stays as it was.
        if (signedIn()) {
            language.settled = true
            return
        }
        val answer = try {
            fetch()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        // What the person chose in the meantime counts.
        if (answer !in LANGUAGES || language.chosen != null) return
        language.settled = true
        language.choose(answer!!)
    }
}
