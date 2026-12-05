package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.colmado.licensing.DeviceCode
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.InetAddress
import java.security.MessageDigest

/** En escritorio se usa el nombre del equipo y del usuario (solo para pruebas). */
@Composable
actual fun rememberDeviceCode(): String = remember {
    val host = runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("equipo")
    val user = System.getProperty("user.name") ?: "usuario"
    val hash = MessageDigest.getInstance("SHA-256").digest("colmado:desktop:$host:$user".toByteArray())
    DeviceCode.fromHash(hash)
}

@Composable
actual fun rememberShareText(chooserTitle: String): (String) -> Unit = remember {
    { text: String ->
        val clipboard = java.awt.Toolkit.getDefaultToolkit().systemClipboard
        clipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
    }
}

@Composable
actual fun rememberTextFilePicker(onResult: (String?) -> Unit): () -> Unit = {
    val dialog = FileDialog(null as Frame?, "Seleccionar licencia", FileDialog.LOAD)
    dialog.isVisible = true
    val name = dialog.file
    onResult(if (name == null) null else runCatching { File(dialog.directory, name).readText() }.getOrNull())
}
