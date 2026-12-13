package com.example.colmado.platform

import androidx.compose.runtime.Composable

// Plataforma sin soporte de activación por ahora: valores de demostración.

@Composable
actual fun rememberDeviceCode(): String = "CLM-DEMO-0000-0000-0000"

@Composable
actual fun rememberShareText(chooserTitle: String): (String) -> Unit = {}

@Composable
actual fun rememberTextFilePicker(onResult: (String?) -> Unit): () -> Unit = { onResult(null) }

@Composable
actual fun rememberFileExporter(): (com.example.colmado.data.export.ExportFile) -> Unit = {}

@Composable
actual fun rememberXlsxPicker(onResult: (Map<String, String>?) -> Unit): () -> Unit = { onResult(null) }
