package com.example.colmado.data

// Aún sin implementar en esta plataforma.
actual object PinHasher {
    actual fun newSalt(): String = throw UnsupportedOperationException("PIN no disponible en esta plataforma")
    actual fun hash(pin: String, salt: String): String = throw UnsupportedOperationException("PIN no disponible en esta plataforma")
}
