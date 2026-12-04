package com.example.colmado.platform

import androidx.compose.runtime.Composable

/** Resultado de una operación con huella. */
sealed interface BiometricResult {
    /** Huella válida. En [BiometricAuth.authenticate], [userId] es el usuario que la activó. */
    data class Success(val userId: String?) : BiometricResult
    data object Cancelled : BiometricResult
    data class Error(val message: String) : BiometricResult
    /** Se registró una huella nueva en el móvil: la activación ya no vale y hay que repetirla con el PIN. */
    data object Invalidated : BiometricResult
}

/**
 * Entrada con huella (solo para el administrador).
 * La huella no identifica a la persona: solo confirma que es una huella registrada en el móvil.
 * Por eso se liga a una clave segura que se invalida al registrar una huella nueva.
 */
interface BiometricAuth {
    /** El dispositivo tiene lector y al menos una huella registrada. */
    val available: Boolean

    /** Usuario que tiene la huella activada en este dispositivo, si lo hay. */
    fun enabledUserId(): String?

    /** Pide la huella y, si es válida, la deja activada para [userId]. */
    fun enable(userId: String, onResult: (BiometricResult) -> Unit)

    fun disable()

    /** Pide la huella para entrar; en éxito devuelve el usuario que la activó. */
    fun authenticate(onResult: (BiometricResult) -> Unit)
}

@Composable
expect fun rememberBiometricAuth(): BiometricAuth

/** Plataformas sin huella (escritorio, web…). */
object NoBiometrics : BiometricAuth {
    override val available = false
    override fun enabledUserId(): String? = null
    override fun enable(userId: String, onResult: (BiometricResult) -> Unit) = onResult(BiometricResult.Error("Huella no disponible"))
    override fun disable() = Unit
    override fun authenticate(onResult: (BiometricResult) -> Unit) = onResult(BiometricResult.Error("Huella no disponible"))
}
