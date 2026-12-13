package com.example.colmado.platform

import android.annotation.SuppressLint
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.colmado.licensing.DeviceCode
import java.security.MessageDigest

/**
 * Usa ANDROID_ID: es único por dispositivo y por clave de firma de la app (Android 8+), se mantiene
 * al reinstalar Colmado y cambia tras un restablecimiento de fábrica.
 */
@Composable
actual fun rememberDeviceCode(): String {
    val context = LocalContext.current
    return remember { androidDeviceCode(context) }
}

/** Código de este dispositivo, también fuera de Compose (servicios). */
@SuppressLint("HardwareIds")
fun androidDeviceCode(context: android.content.Context): String {
    val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "desconocido"
    val hash = MessageDigest.getInstance("SHA-256").digest("colmado:android:$androidId".toByteArray())
    return DeviceCode.fromHash(hash)
}

@Composable
actual fun rememberShareText(chooserTitle: String): (String) -> Unit {
    val context = LocalContext.current
    return remember {
        { text: String ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(send, chooserTitle))
        }
    }
}

@Composable
actual fun rememberTextFilePicker(onResult: (String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            onResult(null)
            return@rememberLauncherForActivityResult
        }
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        onResult(text)
    }
    // Los .lic no tienen tipo MIME estándar: se permite cualquier archivo
    return { launcher.launch(arrayOf("*/*")) }
}

/** En Android: se guarda en la caché y se abre «Compartir» (WhatsApp, Telegram, Drive, correo…). */
@Composable
actual fun rememberFileExporter(): (com.example.colmado.data.export.ExportFile) -> Unit {
    val context = LocalContext.current
    return remember {
        { file: com.example.colmado.data.export.ExportFile ->
            // 1) Copia en Documentos › Colmado (queda en el móvil aunque no se comparta)
            val saved = saveToDocuments(context, file)
            android.widget.Toast.makeText(
                context,
                saved.fold({ "Guardado en $it" }, { "No se pudo guardar en Documentos: ${it.message}" }),
                android.widget.Toast.LENGTH_LONG,
            ).show()
            // 2) Compartir (WhatsApp, Telegram, Drive, correo…)
            val dir = java.io.File(context.cacheDir, "documentos").apply { mkdirs() }
            val out = java.io.File(dir, file.name).apply { writeBytes(file.bytes) }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.respaldos", out)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = file.mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Enviar ${file.name}"))
        }
    }
}

/**
 * Guarda [file] en Documentos › Colmado y devuelve la ruta visible. Si ya existe un archivo con ese
 * nombre (el IPV del mismo turno exportado otra vez), se reemplaza en lugar de crear copias.
 * Android 10+: MediaStore, sin permisos. Android 7 a 9: directamente en la carpeta pública.
 */
private fun saveToDocuments(context: android.content.Context, file: com.example.colmado.data.export.ExportFile): Result<String> = runCatching {
    val folder = "Colmado"
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val collection = android.provider.MediaStore.Files.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relative = android.os.Environment.DIRECTORY_DOCUMENTS + "/" + folder + "/"
        val existing = resolver.query(
            collection,
            arrayOf(android.provider.MediaStore.MediaColumns._ID),
            "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(relative, file.name),
            null,
        )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(collection, c.getLong(0)) else null }
        val uri = existing ?: resolver.insert(collection, android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, file.mime)
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, relative)
        }) ?: error("el sistema no dejó crear el archivo")
        resolver.openOutputStream(uri, "wt")?.use { it.write(file.bytes) } ?: error("no se pudo escribir el archivo")
        "Documentos/$folder/${file.name}"
    } else {
        @Suppress("DEPRECATION")
        val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS), folder).apply { mkdirs() }
        java.io.File(dir, file.name).writeBytes(file.bytes)
        "Documentos/$folder/${file.name}"
    }
}

@Composable
actual fun rememberXlsxPicker(onResult: (Map<String, String>?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            onResult(null)
            return@rememberLauncherForActivityResult
        }
        onResult(runCatching { context.contentResolver.openInputStream(uri)?.use { readXlsxEntries(it) } }.getOrNull())
    }
    return {
        launcher.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "application/octet-stream"))
    }
}

/** Los XML de un .xlsx (es un ZIP). */
internal fun readXlsxEntries(input: java.io.InputStream): Map<String, String> {
    val out = HashMap<String, String>()
    java.util.zip.ZipInputStream(input).use { zip ->
        while (true) {
            val e = zip.nextEntry ?: break
            if (!e.isDirectory && (e.name.endsWith(".xml") || e.name.endsWith(".rels"))) out[e.name] = zip.readBytes().decodeToString()
        }
    }
    return out
}
