package com.example.colmado.platform

import com.example.colmado.data.PeerSync
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.desktopDatabase
import com.example.colmado.sync.LanBeacon
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlin.concurrent.thread

/**
 * Sincronización total desde el PC: además de servir sus datos (la tienda), busca en la red los
 * otros equipos del mismo negocio que se anuncian (otro PC, el móvil de la dueña con la tienda
 * abierta…) e intercambia cambios con cada uno cada pocos segundos. Sin códigos.
 */
object DesktopPeerSync {
    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        thread(name = "colmado-sincronizacion-total", isDaemon = true) {
            val code = desktopDeviceCode()
            val name = runCatching { "PC " + InetAddress.getLocalHost().hostName }.getOrDefault("PC")
            while (true) {
                runCatching {
                    val sync = PeerSync(SyncEngine(desktopDatabase(), code), code, name, ::httpTransport)
                    if (sync.ready) {
                        val results = sync.cycle(LanBeacon.findAll(3_000))
                        DesktopShopHost.notePeers(results.filter { it.summary.ok }.map { it.device })
                    }
                }
                Thread.sleep(8_000)
            }
        }
    }

    private fun httpTransport(ip: String, port: Int): (String, ByteArray) -> ByteArray = { op, body ->
        val conn = URL("http://$ip:$port/$op").openConnection() as HttpURLConnection
        conn.connectTimeout = 4_000
        conn.readTimeout = 30_000
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/octet-stream")
        conn.outputStream.use { it.write(body) }
        when (val status = conn.responseCode) {
            200 -> conn.inputStream.use { it.readBytes() }
            403 -> throw com.example.colmado.data.SyncAuthException()
            else -> throw java.io.IOException("El equipo respondió con un error ($status)")
        }
    }
}
