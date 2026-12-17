package com.example.colmado.data

/** Aquí no hay conexión con la nube (solo en el PC y en Android). */
actual object CloudNet {
    actual val supported: Boolean = false

    actual fun request(method: String, url: String, body: ByteArray?, contentType: String?, bearer: String?): CloudResponse =
        throw CloudException("La nube no está disponible en este equipo")

    actual fun gunzip(data: ByteArray): ByteArray = throw CloudException("La nube no está disponible en este equipo")

    actual fun gzip(data: ByteArray): ByteArray = throw CloudException("La nube no está disponible en este equipo")

    actual fun background(block: () -> Unit) = block()
}
