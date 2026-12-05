package com.example.colmado.data

/**
 * Cifrado de los mensajes de sincronización (AES-256-GCM con clave derivada del token del QR):
 * quien se conecte al Wi-Fi sin haber escaneado el QR no puede leer ni inyectar datos.
 */
expect object SyncCrypto {
    fun randomBytes(size: Int): ByteArray
    fun sha256(data: ByteArray): ByteArray

    /** Cifra y autentica: devuelve IV (12 bytes) + texto cifrado + etiqueta. */
    fun seal(key: ByteArray, plain: ByteArray): ByteArray

    /** Descifra; lanza una excepción si la clave no es la correcta o el mensaje fue alterado. */
    fun open(key: ByteArray, sealed: ByteArray): ByteArray
}
