package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.io.File
import java.time.LocalDate

/** Escritorio: archivos en %USERPROFILE%\.colmado\ */
private class FileLicenseStore(private val dir: File = File(System.getProperty("user.home"), ".colmado")) : LicenseStore {
    private val licenseFile = File(dir, "licencia.lic")
    private val lastSeenFile = File(dir, "ultima_fecha_vista.txt")

    override fun loadLicenseText(): String? = licenseFile.takeIf { it.isFile }?.readText()
    override fun saveLicenseText(text: String) { dir.mkdirs(); licenseFile.writeText(text) }
    override fun loadLastSeenDate(): String? = lastSeenFile.takeIf { it.isFile }?.readText()?.trim()
    override fun saveLastSeenDate(date: String) { dir.mkdirs(); lastSeenFile.writeText(date) }
}

@Composable
actual fun rememberLicenseStore(): LicenseStore = remember { FileLicenseStore() }

actual fun todayIso(): String = LocalDate.now().toString()

actual fun formatDateTime(epochMillis: Long): String =
    java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.US).format(java.util.Date(epochMillis))
