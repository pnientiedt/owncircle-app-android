package de.pnientiedt.owncircle.push

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FirebaseMessagingClientTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `firebase starts from the settings of the server, stored for the next start of the app`() {
        PushStore(app).options = PushOptions("project", "123", "api-key", "1:123:android:abc")

        startStoredFirebase(app)
        // A second start does no harm.
        startStoredFirebase(app)

        assertEquals("1:123:android:abc", FirebaseApp.getInstance().options.applicationId)
        assertEquals("123", FirebaseApp.getInstance().options.gcmSenderId)
    }

    @Test
    fun `nothing is collected or started on its own`() {
        val meta = app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA).metaData

        for (name in listOf(
            "firebase_messaging_auto_init_enabled",
            "firebase_analytics_collection_enabled",
            "google_analytics_adid_collection_enabled",
            "firebase_data_collection_default_enabled",
        )) assertFalse(name, meta.getBoolean(name, true))
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(permissions.requestedPermissions!!.any { "AD_ID" in it })
    }
}
