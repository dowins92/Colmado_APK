package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.colmado.licensing.DeviceCode
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.security.MessageDigest

@Composable
actual fun rememberDeviceCode(): String = remember { desktopDeviceCode() }

/**
 * Código de este PC: sale del identificador de la instalación de Windows (MachineGuid), que no
 * cambia al renombrar el equipo ni al cambiar de usuario. Si no se puede leer, se crea uno al azar
 * y se guarda en ~/.colmado/equipo.id.
 */
fun desktopDeviceCode(): String {
    val id = windowsMachineGuid() ?: run {
        val file = File(System.getProperty("user.home"), ".colmado/equipo.id")
        file.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
            ?: java.util.UUID.randomUUID().toString().also { file.parentFile.mkdirs(); file.writeText(it) }
    }
    return DeviceCode.fromHash(MessageDigest.getInstance("SHA-256").digest("colmado:desktop:$id".toByteArray()))
}

private fun windowsMachineGuid(): String? = runCatching {
    if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return null
    val p = ProcessBuilder("reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid").redirectErrorStream(true).start()
    val out = p.inputStream.bufferedReader().readText()
    p.waitFor()
    Regex("MachineGuid\\s+REG_SZ\\s+(\\S+)").find(out)?.groupValues?.get(1)
}.getOrNull()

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

/** En el PC: «Guardar como…» con el nombre propuesto y, al guardar, se abre el archivo. */
@Composable
actual fun rememberFileExporter(): (com.example.colmado.data.export.ExportFile) -> Unit = remember {
    { file: com.example.colmado.data.export.ExportFile ->
        val dialog = FileDialog(null as Frame?, "Guardar ${file.name.substringAfterLast('.').uppercase()}", FileDialog.SAVE).apply {
            this.file = file.name
            isVisible = true
        }
        val chosen = dialog.file
        if (chosen != null) {
            val ext = "." + file.name.substringAfterLast('.')
            val out = File(dialog.directory, if (chosen.endsWith(ext, ignoreCase = true)) chosen else chosen + ext)
            out.writeBytes(file.bytes)
            runCatching { java.awt.Desktop.getDesktop().open(out) }
        }
    }
}

@Composable
actual fun rememberXlsxPicker(onResult: (Map<String, String>?) -> Unit): () -> Unit = {
    val dialog = FileDialog(null as Frame?, "Elegir el Excel de productos", FileDialog.LOAD).apply {
        file = "*.xlsx"
        setFilenameFilter { _, name -> name.endsWith(".xlsx", ignoreCase = true) }
    }
    dialog.isVisible = true
    val name = dialog.file
    onResult(
        if (name == null) null
        else runCatching {
            val out = HashMap<String, String>()
            java.util.zip.ZipFile(File(dialog.directory, name)).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory && (it.name.endsWith(".xml") || it.name.endsWith(".rels")) }
                    .forEach { e -> out[e.name] = zip.getInputStream(e).use { it.readBytes().decodeToString() } }
            }
            out
        }.getOrNull()
    )
}
