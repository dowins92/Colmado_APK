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
