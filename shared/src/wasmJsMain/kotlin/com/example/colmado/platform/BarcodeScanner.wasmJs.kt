package com.example.colmado.platform

import androidx.compose.runtime.Composable

@Composable
actual fun rememberBarcodeScanner(onCode: (String) -> Boolean): BarcodeScanner = BarcodeScanner(false) { _, _ -> }
