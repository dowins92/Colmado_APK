package com.example.colmado.platform

import androidx.compose.runtime.Composable

/**
 * Persistencia de la activación. Se guarda el texto firmado de la licencia (no hace falta cifrarlo:
 * cualquier cambio invalida la firma y se vuelve a verificar en cada arranque) y la fecha más
 * reciente vista, para detectar que alguien atrase el reloj.
 */
interface LicenseStore {
    fun loadLicenseText(): String?

    /** Guarda de forma síncrona: cuando vuelve, la activación ya está en disco. */
    fun saveLicenseText(text: String)

    fun loadLastSeenDate(): String?
    fun saveLastSeenDate(date: String)
}

@Composable
expect fun rememberLicenseStore(): LicenseStore

/** Fecha local de hoy en formato "AAAA-MM-DD". */
expect fun todayIso(): String

/** Almacén en memoria (pruebas y plataformas sin persistencia). */
class InMemoryLicenseStore(private var text: String? = null, private var lastSeen: String? = null) : LicenseStore {
    override fun loadLicenseText() = text
    override fun saveLicenseText(text: String) { this.text = text }
    override fun loadLastSeenDate() = lastSeen
    override fun saveLastSeenDate(date: String) { lastSeen = date }
}

/** "04/12/2026 15:30" en la hora local del dispositivo. */
expect fun formatDateTime(epochMillis: Long): String
