package com.example.colmado.platform

import androidx.compose.runtime.Composable

/**
 * Lector de códigos de barras con la cámara del teléfono. [scan] abre la cámara; cuando lee un
 * código llama a [onCode]. Si [onCode] devuelve true y se pidió modo continuo, la cámara se vuelve
 * a abrir para el siguiente producto (como en una caja); se termina con «atrás».
 */
class BarcodeScanner(val available: Boolean, private val start: (continuous: Boolean, prompt: String) -> Unit) {
    fun scan(prompt: String = "Apunta al código de barras del producto", continuous: Boolean = false) = start(continuous, prompt)
}

@Composable
expect fun rememberBarcodeScanner(onCode: (String) -> Boolean): BarcodeScanner
