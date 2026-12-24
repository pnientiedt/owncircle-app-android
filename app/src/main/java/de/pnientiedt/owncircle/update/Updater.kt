package de.pnientiedt.owncircle.update

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val LATEST = "https://api.github.com/repos/pnientiedt/owncircle-app-android/releases/latest"

/** An answer of GitHub. [known] is false if it says nothing about releases, a refusal for example. */
data class Answer(val release: Release?, val known: Boolean = true)

/**
 * The releases of this app on GitHub. Without sign in, and nothing about the person or the phone is
 * sent. Blocking.
 */
class Updater(private val http: OkHttpClient) {
    /** The update for the version code [installed]; null if GitHub could not be reached. */
    fun latest(installed: Int): Answer? = try {
        val check = http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
        check.newCall(request(LATEST, "application/vnd.github+json")).execute().use { response ->
            when {
                response.isSuccessful -> Answer(updateIn(response.body!!.string(), installed))
                response.code == 404 -> Answer(null)
                else -> Answer(null, known = false)
            }
        }
    } catch (_: IOException) {
        null
    }

    /**
     * The whole APK of [release] in [dir], loaded now unless it is there already. Anything else in
     * [dir] is removed. [progress] gets percent.
     */
    fun download(release: Release, dir: File, progress: (Int) -> Unit): File {
        val file = File(dir, fileName(release))
        dir.mkdirs()
        cleanUp(dir, keep = release)
        if (file.length() == release.size) return file
        val part = File(dir, "${file.name}.part")
        try {
            load(release, part, progress)
            if (!part.renameTo(file)) throw IOException("cannot keep the download")
        } finally {
            part.delete()
        }
        return file
    }

    /** Removes downloads, finished or not, except the finished one of [keep]. */
    fun cleanUp(dir: File, keep: Release?) {
        val kept = keep?.let(::fileName)
        dir.listFiles()?.filter { it.name != kept }?.forEach { it.delete() }
    }

    private fun load(release: Release, part: File, progress: (Int) -> Unit) {
        if (!release.url.startsWith("https://")) throw IOException("not HTTPS")
        http.newCall(request(release.url, "application/octet-stream")).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val digest = MessageDigest.getInstance("SHA-256")
            var loaded = 0L
            var percent = -1
            part.outputStream().use { out ->
                val input = response.body!!.byteStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    loaded += read
                    if (loaded > release.size) throw IOException("longer than announced")
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    val now = (loaded * 100 / release.size).toInt()
                    if (now != percent) {
                        percent = now
                        progress(now)
                    }
                }
            }
            if (loaded != release.size) throw IOException("incomplete")
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && !release.sha256.equals(sha256, ignoreCase = true)) {
                throw IOException("content differs")
            }
        }
    }

    private fun fileName(release: Release) = "owncircle-${release.version}.apk"

    // GitHub wants a user agent; a fixed one tells nothing about the phone.
    private fun request(url: String, accept: String) =
        Request.Builder().url(url).header("Accept", accept).header("User-Agent", "OwnCircle").build()

    companion object {
        /** A client of its own: nothing of the OwnCircle server is shared with GitHub. */
        fun client(): OkHttpClient = OkHttpClient.Builder().followSslRedirects(false).build()
    }
}
