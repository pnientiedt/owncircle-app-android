package de.pnientiedt.owncircle.update

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import de.pnientiedt.owncircle.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

private const val INTERVAL = 6 * 3_600_000L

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

    /** On opening the app. Asks GitHub at most every six hours; failures are silent. */
    suspend fun check() {
        if (!enabled) return
        offer = stored()
        val since = now() - preferences.getLong("checked", 0)
        // A negative time means the clock was set back.
        if (since !in 0 until INTERVAL) ask()
        if (!busy) withContext(io) { updater.cleanUp(dir, offer) }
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
        val file = waiting ?: return
        waiting = null
        val declined = askedPermission && !installer.allowed()
        askedPermission = false
        if (!declined && file.exists()) handOver(file)
    }

    fun paused() {
        foreground = false
    }

    private suspend fun handOver(file: File) {
        // Android does not let an app in the background open anything.
        if (!foreground) {
            waiting = file
            return
        }
        try {
            when {
                !withContext(io) { installer.fits(file) } -> {
                    file.delete()
                    error = R.string.error_update_invalid
                }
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

    private suspend fun ask() {
        val answer = withContext(io) { runCatching { updater.latest(installed) }.getOrNull() } ?: return
        preferences.edit {
            putLong("checked", now())
            if (answer.known) putString("release", answer.release?.let { Json.encodeToString(it) })
        }
        offer = stored()
    }

    /** What was found last, unless the app has caught up with it since. */
    private fun stored(): Release? = preferences.getString("release", null)
        ?.let { runCatching { Json.decodeFromString<Release>(it) }.getOrNull() }
        ?.takeIf { it.code > installed }
}
