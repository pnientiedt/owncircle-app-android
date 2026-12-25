package de.pnientiedt.owncircle.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/** Reads one QR code; a cancelled scan calls neither. */
fun interface CodeScanner {
    fun scan(found: (String) -> Unit, failed: () -> Unit)
}

/** The code scanner of Google Play services: it shows the camera itself, the app needs no permission. */
private fun playServicesScanner(context: Context) = CodeScanner { found, failed ->
    runCatching {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { code -> code.rawValue?.let(found) ?: failed() }
            .addOnFailureListener { failed() }
    }.onFailure { failed() }
}

@Composable
fun rememberCodeScanner(): CodeScanner {
    val context = LocalContext.current
    return remember(context) { playServicesScanner(context) }
}
