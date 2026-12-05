package com.example.colmado.platform

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/** Formatos de los productos: EAN/UPC de los envases y los Code 128/39 de etiquetas propias. */
private val PRODUCT_FORMATS = listOf(
    ScanOptions.EAN_13, ScanOptions.EAN_8, ScanOptions.UPC_A, ScanOptions.UPC_E,
    "CODE_128", "CODE_39", "CODE_93", "ITF", "CODABAR", ScanOptions.QR_CODE,
)

@Composable
actual fun rememberBarcodeScanner(onCode: (String) -> Boolean): BarcodeScanner {
    val callback by rememberUpdatedState(onCode)
    // Se guarda por si Android recrea la pantalla mientras la cámara está abierta
    var continuous by rememberSaveable { mutableStateOf(false) }
    var prompt by rememberSaveable { mutableStateOf("") }
    lateinit var relaunch: () -> Unit
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val code = result.contents?.trim()?.takeIf { it.isNotEmpty() } ?: return@rememberLauncherForActivityResult // «atrás»: se termina
        if (callback(code) && continuous) relaunch()
    }
    relaunch = {
        launcher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(PRODUCT_FORMATS)
                .setPrompt(if (continuous) "$prompt\n(atrás para terminar)" else prompt)
                .setBeepEnabled(true)
                .setOrientationLocked(false)
        )
    }
    return remember { BarcodeScanner(true) { c, p -> continuous = c; prompt = p; relaunch() } }
}
