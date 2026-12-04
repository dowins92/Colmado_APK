package com.example.colmado.data

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * PBKDF2-HMAC-SHA256 implementado sobre Mac("HmacSHA256"), disponible en todas las versiones de Android
 * (SecretKeyFactory "PBKDF2WithHmacSHA256" solo existe desde Android 8). Mismo resultado en Android y escritorio.
 */
actual object PinHasher {
    // Suficiente para un PIN en un móvil modesto sin hacer esperar al vendedor
    const val ITERATIONS = 60_000
    private const val KEY_BYTES = 32

    actual fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()

    actual fun hash(pin: String, salt: String): String =
        pbkdf2(pin.encodeToByteArray(), salt.encodeToByteArray(), ITERATIONS, KEY_BYTES).toHex()

    fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, keyBytes: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password, "HmacSHA256")) }
        val hLen = mac.macLength
        val out = ByteArray(keyBytes)
        var block = 1
        var offset = 0
        while (offset < keyBytes) {
            mac.update(salt)
            mac.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            var u = mac.doFinal()
            val t = u.copyOf()
            repeat(iterations - 1) {
                u = mac.doFinal(u)
                for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
            }
            val n = minOf(hLen, keyBytes - offset)
            System.arraycopy(t, 0, out, offset, n)
            offset += n
            block++
        }
        return out
    }

    private fun ByteArray.toHex() = joinToString("") { ((it.toInt() and 0xFF) + 0x100).toString(16).substring(1) }
}
