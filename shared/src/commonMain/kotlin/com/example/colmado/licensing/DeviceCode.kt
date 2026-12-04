package com.example.colmado.licensing

/**
 * Código de dispositivo de Colmado: "CLM-XXXX-XXXX-XXXX-XXXX".
 *
 * Se calcula a partir de un hash del identificador del dispositivo. Usa el alfabeto Base32 de
 * Crockford (sin I, L, O ni U, para evitar confusiones al dictarlo o teclearlo). El último
 * carácter es un dígito de control, así el generador de licencias detecta errores de tecleo.
 * Este archivo lo comparten la app y "Colmado Licencias".
 */
object DeviceCode {
    const val PREFIX = "CLM"
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val BODY_LENGTH = 15

    /** Construye el código a partir del hash (SHA-256) del identificador del dispositivo. */
    fun fromHash(hash: ByteArray): String {
        require(hash.size >= 10) { "El hash debe tener al menos 10 bytes" }
        // 15 caracteres de 5 bits = 75 bits tomados del hash
        val body = StringBuilder()
        var buffer = 0
        var bits = 0
        var i = 0
        while (body.length < BODY_LENGTH) {
            if (bits < 5) {
                buffer = (buffer shl 8) or (hash[i++].toInt() and 0xFF)
                bits += 8
            }
            bits -= 5
            body.append(ALPHABET[(buffer shr bits) and 0x1F])
        }
        val raw = body.toString() + checkChar(body.toString())
        return PREFIX + "-" + raw.chunked(4).joinToString("-")
    }

    /** Normaliza lo que teclee el usuario: mayúsculas, sin espacios, O→0, I/L→1. */
    fun normalize(input: String): String {
        val clean = input.uppercase()
            .replace('O', '0').replace('I', '1').replace('L', '1')
            .filter { it in ALPHABET }
        val body = clean.removePrefix("C1M") // "CLM" tras normalizar
        return if (body.length == BODY_LENGTH + 1) PREFIX + "-" + body.chunked(4).joinToString("-") else input.trim().uppercase()
    }

    /** Comprueba formato y dígito de control. */
    fun isValid(code: String): Boolean {
        val parts = normalize(code).split("-")
        if (parts.size != 5 || parts[0] != PREFIX) return false
        val raw = parts.drop(1).joinToString("")
        if (raw.length != BODY_LENGTH + 1 || raw.any { it !in ALPHABET }) return false
        return checkChar(raw.dropLast(1)) == raw.last()
    }

    private fun checkChar(body: String): Char {
        var sum = 0
        body.forEachIndexed { index, c -> sum += ALPHABET.indexOf(c) * (index + 1) }
        return ALPHABET[sum % ALPHABET.length]
    }
}
