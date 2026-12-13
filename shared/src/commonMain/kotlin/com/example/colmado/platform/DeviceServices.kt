package com.example.colmado.platform

import androidx.compose.runtime.Composable

/** Código de dispositivo ("CLM-XXXX-XXXX-XXXX-XXXX") de este equipo. */
@Composable
expect fun rememberDeviceCode(): String

/** Devuelve una acción que abre el diálogo del sistema para compartir un texto. */
@Composable
expect fun rememberShareText(chooserTitle: String = "Compartir"): (String) -> Unit

/**
 * Devuelve una acción que abre el selector de archivos del sistema; [onResult] recibe el
 * contenido de texto del archivo elegido, o null si se canceló o no se pudo leer.
 */
@Composable
expect fun rememberTextFilePicker(onResult: (String?) -> Unit): () -> Unit

/**
 * Devuelve una acción para entregar un archivo generado (IPV en Excel o PDF…): en Android se abre
 * «Compartir» (WhatsApp, Telegram, Drive…); en el PC se elige dónde guardarlo y se abre.
 */
@Composable
expect fun rememberFileExporter(): (com.example.colmado.data.export.ExportFile) -> Unit

/**
 * Devuelve una acción que abre el selector de archivos para elegir un Excel (.xlsx); [onResult]
 * recibe sus archivos XML (ruta dentro del libro → texto), o null si se canceló o no se pudo leer.
 */
@Composable
expect fun rememberXlsxPicker(onResult: (Map<String, String>?) -> Unit): () -> Unit
