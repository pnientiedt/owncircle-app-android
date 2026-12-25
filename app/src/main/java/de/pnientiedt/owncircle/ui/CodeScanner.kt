package de.pnientiedt.owncircle.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Reads one QR code; a cancelled scan calls neither. */
interface CodeScanner {
    /** Whether Play services have the scanner on this phone already. */
    suspend fun installed(): Boolean

    /** Downloads the scanner; throws if that does not work. */
    suspend fun install()

    fun scan(found: (String) -> Unit, failed: () -> Unit)
}

/** The code scanner of Google Play services: it shows the camera itself, the app needs no permission. */
private class PlayServicesScanner(private val context: Context) : CodeScanner {
    private fun client() = GmsBarcodeScanning.getClient(
        context,
        GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
    )

    override suspend fun installed(): Boolean = suspendCancellableCoroutine { next ->
        ModuleInstall.getClient(context).areModulesAvailable(client())
            .addOnSuccessListener { next.resume(it.areModulesAvailable()) }
            .addOnFailureListener { next.resumeWithException(it) }
    }

    /** An accepted request is not yet a module: the listener says when the download has ended. */
    override suspend fun install() {
        val modules = ModuleInstall.getClient(context)
        val done = CompletableDeferred<Unit>()
        val listener = InstallStatusListener { update ->
            when (update.installState) {
                InstallState.STATE_COMPLETED -> done.complete(Unit)
                InstallState.STATE_FAILED, InstallState.STATE_CANCELED ->
                    done.completeExceptionally(IOException("scanner download failed"))
            }
        }
        modules.installModules(ModuleInstallRequest.newBuilder().addApi(client()).setListener(listener).build())
            .addOnSuccessListener { if (it.areModulesAlreadyInstalled()) done.complete(Unit) }
            .addOnFailureListener { done.completeExceptionally(it) }
        try {
            done.await()
        } finally {
            modules.unregisterListener(listener)
        }
    }

    override fun scan(found: (String) -> Unit, failed: () -> Unit) {
        runCatching {
            client().startScan()
                .addOnSuccessListener { code -> code.rawValue?.let(found) ?: failed() }
                .addOnFailureListener { failed() }
        }.onFailure { failed() }
    }
}

@Composable
fun rememberCodeScanner(): CodeScanner {
    val context = LocalContext.current
    return remember(context) { PlayServicesScanner(context) }
}
