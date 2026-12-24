package de.pnientiedt.owncircle.update

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import androidx.test.core.app.ApplicationProvider
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.IOException
import java.security.MessageDigest

const val APK_URL = "https://github.com/example/app/releases/download/v9.0.0/owncircle.apk"

fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** The answer of GitHub's "latest release", cut down to what matters and a little more. */
fun releaseJson(
    tag: String = "v9.0.0",
    draft: Boolean = false,
    prerelease: Boolean = false,
    asset: String = "owncircle.apk",
    url: String = APK_URL,
    size: Int = 1000,
    digest: String? = null,
    state: String = "uploaded",
) = """{
  "url": "https://api.github.com/repos/example/app/releases/1", "id": 1, "tag_name": "$tag", "name": "$tag",
  "draft": $draft, "prerelease": $prerelease, "author": {"login": "bot"},
  "assets": [{"id": 2, "name": "$asset", "label": "", "state": "$state", "size": $size,
    "digest": ${digest?.let { "\"sha256:$it\"" }}, "browser_download_url": "$url"}],
  "body": "notes"
}"""

/** Stands in for GitHub in front of the real client; nothing leaves the machine. */
class FakeGitHub : Interceptor {
    var apk = ByteArray(1000) { it.toByte() }
    var release = releaseJson(size = 1000)
    var status = 200
    var offline = false

    /** The download breaks off after this many bytes. */
    var breakAfter: Int? = null
    val requests = mutableListOf<Request>()

    val client: OkHttpClient = Updater.client().newBuilder().addInterceptor(this).build()

    val downloads get() = requests.count { it.url.toString() == APK_URL }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        requests += request
        if (offline) throw IOException("offline")
        val body = if (request.url.toString() == APK_URL) apkBody() else release.toResponseBody()
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("").body(body).build()
    }

    private fun apkBody(): ResponseBody {
        val end = breakAfter ?: return apk.toResponseBody()
        val data = Buffer().write(apk, 0, end)
        val source = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (data.exhausted()) throw IOException("connection lost")
                return data.read(sink, byteCount)
            }

            override fun timeout() = Timeout.NONE
            override fun close() = Unit
        }.buffer()
        return object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength() = apk.size.toLong()
            override fun source(): BufferedSource = source
        }
    }
}

private fun signedBy(key: String) = SigningInfo().also { shadowOf(it).setSignatures(arrayOf(Signature(key.toByteArray()))) }

private val app get() = ApplicationProvider.getApplicationContext<Application>()

/** Signs the installed app of the test. */
fun installedSignedBy(key: String) {
    shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).signingInfo = signedBy(key)
}

/** What Android reads from the downloaded [file]. */
fun archive(file: File, packageName: String = app.packageName, version: Long = 90_000, key: String = "ours") {
    val info = PackageInfo()
    info.packageName = packageName
    info.longVersionCode = version
    info.signingInfo = signedBy(key)
    shadowOf(app.packageManager).setPackageArchiveInfo(file.path, info)
}
