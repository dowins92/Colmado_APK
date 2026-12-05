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
