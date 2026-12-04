package com.example.colmado.licensing

import com.example.colmado.platform.LicenseStore

/** Estado de la licencia del dispositivo, calculado en cada arranque. */
sealed interface LicenseState {
    /** No hay licencia válida para este dispositivo: hay que activar. */
    data object NotActivated : LicenseState

    /** Licencia vigente; [daysLeft] cuenta el día de hoy (0 = vence hoy). */
    data class Active(val license: License, val daysLeft: Int) : LicenseState {
        val expiringSoon get() = daysLeft <= LicenseManager.WARNING_DAYS
    }

    /** Licencia vencida: la app pasa a solo lectura. */
    data class Expired(val license: License) : LicenseState

    /** La fecha del dispositivo es anterior a la última vista: se ha atrasado el reloj. */
    data class ClockTampered(val lastSeen: String, val today: String) : LicenseState
}

/**
 * Lógica de activación: verifica, guarda y evalúa la licencia.
 * Es independiente de la plataforma (el almacenamiento y la fecha se inyectan) para poder probarla.
 */
class LicenseManager(
    private val store: LicenseStore,
    private val deviceCode: String,
    private val today: () -> String,
    private val publicKey: String = LicensePublicKey.VALUE,
) {
    fun evaluate(): LicenseState {
        val now = today()
        val lastSeen = store.loadLastSeenDate()
        // Margen de 1 día por cambios de zona horaria o viajes
        if (lastSeen != null && Dates.toEpochDay(now) < Dates.toEpochDay(lastSeen) - 1) {
            return LicenseState.ClockTampered(lastSeen, now)
        }
        if (lastSeen == null || now > lastSeen) store.saveLastSeenDate(now)

        val text = store.loadLicenseText() ?: return LicenseState.NotActivated
        return when (val check = LicenseVerifier.check(text, deviceCode, now, publicKey)) {
            is LicenseCheck.Valid -> LicenseState.Active(check.license, Dates.daysBetween(now, check.license.expiresOn))
            is LicenseCheck.Expired -> LicenseState.Expired(check.license)
            // Guardada pero ya no válida (p. ej. copia de seguridad restaurada en otro móvil): reactivar
            else -> LicenseState.NotActivated
        }
    }

    /**
     * Intenta activar con el texto de una licencia. Solo guarda licencias válidas y vigentes;
     * la guarda antes de devolver el resultado, así que cerrar la app justo después no la pierde.
     */
    fun activate(text: String): LicenseCheck {
        val check = LicenseVerifier.check(text, deviceCode, today(), publicKey)
        if (check is LicenseCheck.Valid) store.saveLicenseText(text.trim())
        return check
    }

    companion object {
        /** Días antes del vencimiento en los que se avisa. */
        const val WARNING_DAYS = 15
    }
}

/** Utilidades de fechas ISO "AAAA-MM-DD" sin dependencias externas. */
object Dates {
    /** Días desde 1970-01-01 (algoritmo de calendario civil de Howard Hinnant). */
    fun toEpochDay(iso: String): Long {
        val (y0, m, d) = iso.trim().split('-').map { it.toInt() }
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era.toLong() * 146097 + doe - 719468
    }

    fun daysBetween(fromIso: String, toIso: String): Int = (toEpochDay(toIso) - toEpochDay(fromIso)).toInt()

    /** "2027-12-04" → "4 de diciembre de 2027" */
    fun format(iso: String): String {
        val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
        val parts = iso.split('-')
        if (parts.size != 3) return iso
        val month = parts[1].toIntOrNull()?.let { months.getOrNull(it - 1) } ?: return iso
        return "${parts[2].toInt()} de $month de ${parts[0]}"
    }
}
