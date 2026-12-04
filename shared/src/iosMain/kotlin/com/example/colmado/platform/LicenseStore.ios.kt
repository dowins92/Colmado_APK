package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

// Sin persistencia ni licencias en esta plataforma todavía.
@Composable
actual fun rememberLicenseStore(): LicenseStore = remember { InMemoryLicenseStore() }

actual fun todayIso(): String = "1970-01-01"

actual fun formatDateTime(epochMillis: Long): String = epochMillis.toString()
