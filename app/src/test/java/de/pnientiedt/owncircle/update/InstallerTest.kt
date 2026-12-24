package de.pnientiedt.owncircle.update

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import java.io.File

/**
 * Android 13 before its first quarterly release: the certificates of an APK file are only read when
 * the old GET_SIGNATURES is asked for.
 */
@Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
class EarlyAndroid13PackageManager : ShadowApplicationPackageManager() {
    @Suppress("DEPRECATION")
    @Implementation
    override fun getPackageArchiveInfo(archiveFilePath: String, flags: Int): PackageInfo? =
        super.getPackageArchiveInfo(archiveFilePath, flags)?.let { found ->
            PackageInfo().also {
                it.packageName = found.packageName
                it.longVersionCode = found.longVersionCode
                if (flags and PackageManager.GET_SIGNATURES != 0) it.signingInfo = found.signingInfo
            }
        }
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [EarlyAndroid13PackageManager::class])
class InstallerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `the signature is read on every Android 13 too`() {
        val file = File(app.cacheDir, "updates/owncircle-9.0.0.apk")
        installedSignedBy("ours")
        archive(file)

        assertTrue(Installer(app).fits(file))
    }
}
