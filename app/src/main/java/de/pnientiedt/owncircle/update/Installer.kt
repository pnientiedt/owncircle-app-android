package de.pnientiedt.owncircle.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File

/** Hands a downloaded APK over to Android. */
class Installer(private val context: Context) {
    private val packages get() = context.packageManager

    /** Whether [file] is this app, signed like the installed one, and newer than it. */
    fun fits(file: File): Boolean {
        val apk = packages.getPackageArchiveInfo(file.path, ARCHIVE_FLAGS) ?: return false
        val own = packages.getPackageInfo(context.packageName, FLAGS)
        val signers = signers(own)
        return apk.packageName == context.packageName &&
            apk.longVersionCode > own.longVersionCode &&
            signers.isNotEmpty() && signers(apk) == signers
    }

    fun allowed(): Boolean = packages.canRequestPackageInstalls()

    fun askPermission() =
        start(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        start(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    private fun start(intent: Intent) = context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun signers(info: PackageInfo) = info.signingInfo?.apkContentsSigners.orEmpty().toSet()

    private companion object {
        const val FLAGS = PackageManager.GET_SIGNING_CERTIFICATES

        // Android 13 before its first quarterly release reads the certificates of an APK file only
        // when the old flag is set too; signingInfo stays empty otherwise.
        @Suppress("DEPRECATION")
        const val ARCHIVE_FLAGS = FLAGS or PackageManager.GET_SIGNATURES
    }
}
