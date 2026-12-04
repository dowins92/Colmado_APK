package com.example.colmado.licensing

// Sin verificación criptográfica en esta plataforma todavía: ninguna licencia se da por válida.
actual object LicenseSignature {
    actual fun verify(payload: ByteArray, signature: ByteArray, publicKeyBase64: String): Boolean = false
}
