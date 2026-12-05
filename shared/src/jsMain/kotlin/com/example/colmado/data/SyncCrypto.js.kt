package com.example.colmado.data

// La sincronización por Wi-Fi solo existe en Android por ahora.
actual object SyncCrypto {
    actual fun randomBytes(size: Int): ByteArray = throw UnsupportedOperationException("Sincronización no disponible en esta plataforma")
    actual fun sha256(data: ByteArray): ByteArray = throw UnsupportedOperationException("Sincronización no disponible en esta plataforma")
    actual fun seal(key: ByteArray, plain: ByteArray): ByteArray = throw UnsupportedOperationException("Sincronización no disponible en esta plataforma")
    actual fun open(key: ByteArray, sealed: ByteArray): ByteArray = throw UnsupportedOperationException("Sincronización no disponible en esta plataforma")
}
