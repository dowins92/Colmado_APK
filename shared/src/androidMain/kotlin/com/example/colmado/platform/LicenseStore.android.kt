package com.example.colmado.platform

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class AndroidLicenseStore(context: Context) : LicenseStore {
    private val prefs = context.applicationContext.getSharedPreferences("colmado_licencia", Context.MODE_PRIVATE)

    override fun loadLicenseText(): String? = prefs.getString(KEY_LICENSE, null)

    // commit() escribe en disco antes de volver: si la app se cierra justo después, la activación queda guardada
    override fun saveLicenseText(text: String) {
        prefs.edit().putString(KEY_LICENSE, text).commit()
    }

    override fun loadLastSeenDate(): String? = prefs.getString(KEY_LAST_SEEN, null)

    override fun saveLastSeenDate(date: String) {
        prefs.edit().putString(KEY_LAST_SEEN, date).commit()
    }

    companion object {
        const val KEY_LICENSE = "licencia"
        const val KEY_LAST_SEEN = "ultima_fecha_vista"
    }
}

@Composable
actual fun rememberLicenseStore(): LicenseStore {
    val context = LocalContext.current
    return remember { AndroidLicenseStore(context) }
}

actual fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

actual fun formatDateTime(epochMillis: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(epochMillis))
