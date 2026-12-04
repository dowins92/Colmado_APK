package com.example.colmado.licensing

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * Firma de licencias (solo en escritorio, para "Colmado Licencias").
 * La clave privada NUNCA va en la app ni en el repositorio.
 */
object LicenseSigner {
    data class KeyPairText(val privateKeyBase64: String, val publicKeyBase64: String)

    /** Nuevo par de claves ECDSA P-256. */
    fun generateKeyPair(): KeyPairText {
        val pair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        }.generateKeyPair()
        val enc = Base64.getEncoder()
        return KeyPairText(enc.encodeToString(pair.private.encoded), enc.encodeToString(pair.public.encoded))
    }

    fun privateKey(base64: String): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64.trim())))

    /** Devuelve el texto completo del archivo .lic. */
    fun sign(license: License, privateKey: PrivateKey): String {
        val payload = LicenseCodec.payload(license)
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(payload)
            sign()
        }
        return LicenseCodec.encode(payload, signature)
    }

    /** Huella corta de una clave pública, para identificarla a simple vista. */
    fun fingerprint(publicKeyBase64: String): String =
        MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(publicKeyBase64.trim()))
            .take(6).joinToString(":") { "%02X".format(it) }

    /** Número de serie aleatorio, p. ej. "LIC-7KQ2-M9XD". */
    fun newSerial(random: SecureRandom = SecureRandom()): String {
        val alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        val chars = (1..8).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
        return "LIC-" + chars.chunked(4).joinToString("-")
    }
}
