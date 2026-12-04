package com.example.colmado.platform

import android.content.Context
import android.content.ContextWrapper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Huella con BiometricPrompt + clave AES del Android Keystore:
 * - la clave solo se usa tras validar una huella (setUserAuthenticationRequired);
 * - se invalida si se registra una huella nueva (setInvalidatedByBiometricEnrollment),
 *   así nadie puede añadir su huella para entrar en la cuenta del administrador.
 * Con la clave se cifra el id del usuario; entrar con huella = descifrarlo.
 */
private class AndroidBiometricAuth(private val activity: FragmentActivity) : BiometricAuth {
    private val prefs = activity.getSharedPreferences("colmado_huella", Context.MODE_PRIVATE)

    override val available: Boolean
        get() = BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    override fun enabledUserId(): String? =
        if (prefs.contains(KEY_DATA) && secretKey() != null) prefs.getString(KEY_USER, null) else null

    override fun enable(userId: String, onResult: (BiometricResult) -> Unit) {
        val cipher = runCatching {
            createKey()
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        }.getOrElse { onResult(BiometricResult.Error("No se pudo preparar la huella: ${it.message}")); return }

        prompt(cipher, "Activar entrada con huella", "Pon el dedo en el lector para confirmar", onResult) { result ->
            val c = result.cryptoObject?.cipher ?: return@prompt onResult(BiometricResult.Error("Huella no verificada"))
            runCatching {
                val data = c.doFinal(userId.encodeToByteArray())
                prefs.edit()
                    .putString(KEY_USER, userId)
                    .putString(KEY_IV, Base64.encodeToString(c.iv, Base64.NO_WRAP))
                    .putString(KEY_DATA, Base64.encodeToString(data, Base64.NO_WRAP))
                    .commit()
            }.onSuccess { onResult(BiometricResult.Success(userId)) }
                .onFailure { onResult(BiometricResult.Error("No se pudo guardar: ${it.message}")) }
        }
    }

    override fun disable() {
        prefs.edit().clear().commit()
        runCatching { keyStore().deleteEntry(ALIAS) }
    }

    override fun authenticate(onResult: (BiometricResult) -> Unit) {
        val iv = prefs.getString(KEY_IV, null)
        val data = prefs.getString(KEY_DATA, null)
        val key = secretKey()
        if (iv == null || data == null || key == null) return onResult(BiometricResult.Error("La huella no está activada"))
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            // Se registró una huella nueva en el móvil
            disable()
            return onResult(BiometricResult.Invalidated)
        } catch (e: Exception) {
            return onResult(BiometricResult.Error("No se pudo usar la huella: ${e.message}"))
        }
        prompt(cipher, "Entrar con huella", "Administrador", onResult) { result ->
            val c = result.cryptoObject?.cipher ?: return@prompt onResult(BiometricResult.Error("Huella no verificada"))
            runCatching { c.doFinal(Base64.decode(data, Base64.NO_WRAP)).decodeToString() }
                .onSuccess { onResult(BiometricResult.Success(it)) }
                .onFailure { onResult(BiometricResult.Error("No se pudo verificar la huella")) }
        }
    }

    // ---- Interno ----

    /** Muestra el diálogo del sistema; [onError] recibe la cancelación o el error. */
    private fun prompt(
        cipher: Cipher,
        title: String,
        subtitle: String,
        onError: (BiometricResult) -> Unit,
        onSuccess: (BiometricPrompt.AuthenticationResult) -> Unit,
    ) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess(result)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_USER_CANCELED || errorCode == BiometricPrompt.ERROR_CANCELED
                onError(if (cancelled) BiometricResult.Cancelled else BiometricResult.Error(errString.toString()))
            }
            // onAuthenticationFailed (dedo no reconocido): el propio diálogo deja reintentar
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Usar PIN")
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            .authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secretKey(): SecretKey? = runCatching { keyStore().getKey(ALIAS, null) as? SecretKey }.getOrNull()

    private fun createKey() {
        runCatching { keyStore().deleteEntry(ALIAS) }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    companion object {
        const val ALIAS = "colmado_admin_huella"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_USER = "usuario"
        const val KEY_IV = "iv"
        const val KEY_DATA = "dato"
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@Composable
actual fun rememberBiometricAuth(): BiometricAuth {
    val context = LocalContext.current
    return remember(context) { context.findFragmentActivity()?.let { AndroidBiometricAuth(it) } ?: NoBiometrics }
}
