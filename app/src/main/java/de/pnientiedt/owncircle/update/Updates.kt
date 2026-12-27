package de.pnientiedt.owncircle.update

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.pnientiedt.owncircle.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** Only so that turning the phone or switching back and forth does not ask again. */
private const val MIN_GAP = 60_000L
private const val DAY = 24 * 60 * 60_000L

/** How far a search the person asked for has come. */
enum class Search { RUNNING, FOUND, CURRENT, FAILED }

/**
 * The update the app offers and how far installing it has come. Call on the main thread.
 *
 * [installed] is the version code of the running app; a build that is not [enabled] asks nobody.
 */
class Updates(
    context: Context,
    private val updater: Updater,
    private val installed: Int,
    val enabled: Boolean,
    private val now: () -> Long,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val preferences = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val dir = File(context.cacheDir, "updates")
    private val installer = Installer(context)

    var offer by mutableStateOf<Release?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    /** Percent of the download, once it has begun. */
    var progress by mutableStateOf<Int?>(null)
        private set

    /** The last failure, a string resource. */
    var error by mutableStateOf<Int?>(null)
        private set

    private var foreground = false

    /** A loaded APK that waits for the app to be in front again. */
    private var waiting: File? = null

    /** The wait is for the permission to install: without it, the return ends the wait. */
    private var askedPermission = false

    /** The question to GitHub that is on its way: whether it gets an answer. */
    private var asking: CompletableDeferred<Boolean>? = null

    /** What the last [search] has to say, until the app is opened again. */
    var search by mutableStateOf<Search?>(null)
        private set

    /** When GitHub last answered; also in the preferences, for the next start. */
    private var answered by mutableLongStateOf(preferences.getLong("answered", 0))

    /** GitHub has said within the last day that there is nothing newer. */
    val upToDate: Boolean
        get() = offer == null && now() - answered in 0 until DAY

    /** On opening the app. Asks GitHub, unless it has just answered; failures are silent. */
    suspend fun check() {
        if (!enabled) return
        offer = stored()
        if (search != Search.RUNNING) search = null
        val since = now() - preferences.getLong("answered", 0)
        // A negative time means the clock was set back.
        if (asking == null && since !in 0 until MIN_GAP) ask()
        if (!busy) withContext(io) { updater.cleanUp(dir, offer) }
    }

    /** On the tap: asks GitHub now and keeps the outcome in [search]. */
    suspend fun search() {
        if (!enabled || search == Search.RUNNING) return
        search = Search.RUNNING
        var outcome = Search.FAILED
        try {
            if (ask()) outcome = if (offer == null) Search.CURRENT else Search.FOUND
        } finally {
            search = outcome
        }
    }

    /** On the tap: loads the APK and hands it over. */
    suspend fun install() {
        val release = offer ?: return
        if (busy) return
        busy = true
        error = null
        progress = null
        waiting = null
        askedPermission = false
        try {
            handOver(withContext(io) { updater.download(release, dir) { progress = it } })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = R.string.error_update_download
        } finally {
            busy = false
        }
    }

    suspend fun resumed() {
        foreground = true
        if (busy) return
        val file = waiting ?: return
        waiting = null
        val declined = askedPermission && !installer.allowed()
        askedPermission = false
        if (declined || !file.exists()) return
        busy = true
        progress = null
        try {
            handOver(file)
        } finally {
            busy = false
        }
    }

    fun paused() {
        foreground = false
    }

    private suspend fun handOver(file: File) {
        try {
            val fits = withContext(io) { installer.fits(file) }
            when {
                !fits -> {
                    file.delete()
                    error = R.string.error_update_invalid
                }
                // Android does not let an app in the background open anything. Asked after the
                // check, as the app can be left during it.
                !foreground -> waiting = file
                !installer.allowed() -> {
                    waiting = file
                    askedPermission = true
                    installer.askPermission()
                }
                else -> installer.install(file)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = R.string.error_update_install
        }
    }

    /**
     * Asks GitHub and takes over what it says; false if it did not say anything about releases.
     * While a question is on its way, waits for that one instead of asking again.
     */
    private suspend fun ask(): Boolean {
        asking?.let { return it.await() }
        val question = CompletableDeferred<Boolean>()
        asking = question
        var known = false
        try {
            val answer = withContext(io) { runCatching { updater.latest(installed) }.getOrNull() }
            if (answer?.known == true) {
                val answeredNow = now()
                answered = answeredNow
                preferences.edit {
                    putLong("answered", answeredNow)
                    putString("release", answer.release?.let { Json.encodeToString(it) })
                }
                offer = stored()
                known = true
            }
        } finally {
            asking = null
            question.complete(known)
        }
        return known
    }

    /** What was found last, unless the app has caught up with it since. */
    private fun stored(): Release? = preferences.getString("release", null)
        ?.let { runCatching { Json.decodeFromString<Release>(it) }.getOrNull() }
        ?.takeIf { it.code > installed }
}
