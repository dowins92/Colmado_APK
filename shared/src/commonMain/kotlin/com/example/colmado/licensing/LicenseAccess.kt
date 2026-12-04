package com.example.colmado.licensing

import androidx.compose.runtime.compositionLocalOf

/** Lo que la licencia actual permite hacer; disponible en toda la interfaz vía [LocalLicenseAccess]. */
data class LicenseAccess(val state: LicenseState?) {
    val license: License? = when (state) {
        is LicenseState.Active -> state.license
        is LicenseState.Expired -> state.license
        else -> null
    }

    /** Licencia vencida: se puede consultar, pero no vender ni registrar movimientos. */
    val readOnly: Boolean get() = state is LicenseState.Expired

    fun allows(module: LicenseModule): Boolean = license?.modules?.contains(module) ?: true

    companion object {
        const val READ_ONLY_MESSAGE = "Licencia vencida: modo solo lectura. Renueva tu licencia para seguir vendiendo."
    }
}

val LocalLicenseAccess = compositionLocalOf { LicenseAccess(null) }
