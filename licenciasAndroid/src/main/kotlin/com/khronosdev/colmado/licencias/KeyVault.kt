package com.khronosdev.colmado.licencias

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.colmado.licensing.License
import com.example.colmado.licensing.LicenseCodec
import com.example.colmado.licensing.LicensePublicKey
import com.example.colmado.licensing.LicenseSignature
import java.io.File
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Guarda la clave privada de firma de licencias en este móvil:
 * - cifrada con una clave AES del almacén seguro de Android (no se puede extraer del móvil),
 * - y protegida por un PIN de KHRONOS DeV (se guarda solo su hash con sal).
 * La APK nunca lleva la clave: se importa una vez desde el archivo clave_privada.txt.
 */
class KeyVault(private val context: Context) {
    private val prefs = context.getSharedPreferences("boveda", Context.MODE_PRIVATE)
    private val keyFile get() = File(context.filesDir, "clave.cifrada")

    fun hasKey(): Boolean = keyFile.isFile && prefs.contains("pin_hash")

    /** Comprueba la clave contra la clave pública que lleva Colmado y la guarda cifrada. */
    fun import(base64PrivateKey: String, pin: String): Result<Unit> = runCatching {
        require(pin.length in 4..8 && pin.all(Char::isDigit)) { "El PIN debe tener de 4 a 8 cifras" }
        val text = base64PrivateKey.trim()
        val key = runCatching { parse(text) }.getOrElse { error("Ese archivo no es una clave privada válida") }
        // Debe firmar licencias que Colmado acepte (si no, es otra clave)
        val probe = "prueba-colmado".encodeToByteArray()
        if (!LicenseSignature.verify(probe, sign(probe, key), LicensePublicKey.VALUE)) {
            error("Esa clave no corresponde a la de Colmado: las licencias no serían válidas")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, aesKey()) }
        val encrypted = cipher.iv + cipher.doFinal(text.encodeToByteArray())
        keyFile.writeBytes(encrypted)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString("pin_salt", Base64.getEncoder().encodeToString(salt))
            .putString("pin_hash", hash(pin, salt))
            .putInt("fallos", 0)
            .apply()
    }

    /** Desbloquea con el PIN. Tras 5 fallos seguidos, espera un minuto entre intentos. */
    fun unlock(pin: String): Result<PrivateKey> = runCatching {
        val wait = prefs.getLong("bloqueo_hasta", 0) - System.currentTimeMillis()
        if (wait > 0) error("Demasiados intentos. Espera ${wait / 1000 + 1} segundos.")
        val salt = Base64.getDecoder().decode(prefs.getString("pin_salt", "")!!)
        if (hash(pin, salt) != prefs.getString("pin_hash", null)) {
            val fails = prefs.getInt("fallos", 0) + 1
            prefs.edit().putInt("fallos", fails).apply {
                if (fails >= 5) putLong("bloqueo_hasta", System.currentTimeMillis() + 60_000)
            }.apply()
            error("PIN incorrecto")
        }
        prefs.edit().putInt("fallos", 0).remove("bloqueo_hasta").apply()
        val data = keyFile.readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, aesKey(), GCMParameterSpec(128, data.copyOfRange(0, 12)))
        }
        parse(cipher.doFinal(data.copyOfRange(12, data.size)).decodeToString())
    }

    /** Olvida la clave de este móvil (para volver a importarla). */
    fun forget() {
        keyFile.delete()
        prefs.edit().clear().apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }

    /** Texto completo del archivo .lic. */
    fun signLicense(license: License, key: PrivateKey): String {
        val payload = LicenseCodec.payload(license)
        return LicenseCodec.encode(payload, sign(payload, key))
    }

    private fun sign(data: ByteArray, key: PrivateKey): ByteArray =
        Signature.getInstance("SHA256withECDSA").run { initSign(key); update(data); sign() }

    private fun parse(base64: String): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64.trim())))

    private fun hash(pin: String, salt: ByteArray): String {
        var h = salt + pin.encodeToByteArray()
        repeat(20_000) { h = MessageDigest.getInstance("SHA-256").digest(h + salt) }
        return Base64.getEncoder().encodeToString(h)
    }

    private fun aesKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    companion object {
        private const val ALIAS = "colmado_licencias"

        fun newSerial(): String {
            val alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
            val r = SecureRandom()
            return "LIC-" + (1..8).map { alphabet[r.nextInt(alphabet.length)] }.joinToString("").chunked(4).joinToString("-")
        }
    }
}
