package com.example.colmado.sync

import com.example.colmado.data.SyncAuthException
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import kotlin.concurrent.thread

/**
 * Servidor HTTP mínimo para la red local: `POST /<operación>` con el mensaje cifrado en el cuerpo,
 * y `GET /ping` para comprobar que está vivo. Un hilo por conexión; sin dependencias externas.
 */
class MiniHttpServer(
    private val port: Int,
    private val handler: (op: String, body: ByteArray) -> ByteArray,
) {
    private var server: ServerSocket? = null

    fun start() {
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(port)) // todas las interfaces: punto de acceso y Wi-Fi
        }
        server = socket
        thread(name = "colmado-http", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (e: SocketException) { break }
                thread(name = "colmado-http-client", isDaemon = true) { serve(client) }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun serve(client: Socket) = client.use { s ->
        s.soTimeout = 90_000
        val input = BufferedInputStream(s.getInputStream())
        val out = s.getOutputStream()
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return respond(out, 400, "text/plain", "Petición no válida".encodeToByteArray())
        val method = parts[0]
        val path = parts[1].trimStart('/').substringBefore('?')
        var length = 0
        while (true) {
            val header = readLine(input) ?: return
            if (header.isEmpty()) break
            val name = header.substringBefore(':').trim()
            if (name.equals("Content-Length", ignoreCase = true)) length = header.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        if (length < 0 || length > MAX_BODY) return respond(out, 413, "text/plain", "Mensaje demasiado grande".encodeToByteArray())
        val body = readBytes(input, length)
        when {
            method == "GET" && path == "ping" -> respond(out, 200, "text/plain", "colmado".encodeToByteArray())
            method == "POST" && path.isNotEmpty() -> try {
                respond(out, 200, "application/octet-stream", handler(path, body))
            } catch (e: SyncAuthException) {
                respond(out, 403, "text/plain", "No autorizado".encodeToByteArray())
            } catch (e: Exception) {
                respond(out, 500, "text/plain", (e.message ?: "Error").encodeToByteArray())
            }
            else -> respond(out, 404, "text/plain", "No encontrado".encodeToByteArray())
        }
    }

    private fun respond(out: OutputStream, code: Int, type: String, body: ByteArray) {
        val reason = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Payload Too Large"; else -> "Error" }
        out.write("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".encodeToByteArray())
        out.write(body)
        out.flush()
    }

    /** Línea terminada en CRLF (cabeceras HTTP, en ASCII). */
    private fun readLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString(Charsets.ISO_8859_1.name())
            if (b == '\n'.code) return buf.toString(Charsets.ISO_8859_1.name()).trimEnd('\r')
            buf.write(b)
            if (buf.size() > 8192) return null
        }
    }

    private fun readBytes(input: InputStream, length: Int): ByteArray {
        val data = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(data, read, length - read)
            if (n == -1) break
            read += n
        }
        return data
    }

    companion object {
        private const val MAX_BODY = 64 * 1024 * 1024
    }
}
