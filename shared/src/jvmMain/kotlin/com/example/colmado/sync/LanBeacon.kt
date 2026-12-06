package com.example.colmado.sync

import com.example.colmado.data.FoundPeer
import com.example.colmado.data.ShopBeacon
import com.example.colmado.data.SyncProtocol
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/**
 * Anuncio de los equipos de Colmado en la red local (UDP): cada equipo que sirve datos dice «aquí
 * estoy» cada 2 s y los demás del mismo negocio lo encuentran solos. El aviso no lleva claves.
 */
object LanBeacon {
    /** Anuncia [beacon] mientras [running] sea true (en un hilo aparte). */
    fun announce(beacon: ShopBeacon, running: () -> Boolean): Thread = thread(name = "colmado-anuncio", isDaemon = true) {
        val data = SyncProtocol.beacon(beacon).encodeToByteArray()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                while (running()) {
                    targets().forEach { addr ->
                        runCatching { socket.send(DatagramPacket(data, data.size, addr, SyncProtocol.BEACON_PORT)) }
                    }
                    Thread.sleep(2_000)
                }
            }
        }
    }

    /** El primer aviso que acepte [accept] en [timeoutMs], con la dirección de quien lo envió. */
    fun find(timeoutMs: Int, accept: (ShopBeacon) -> Boolean): Pair<ShopBeacon, String>? {
        var result: Pair<ShopBeacon, String>? = null
        listen(timeoutMs) { b, ip -> if (accept(b)) { result = b to ip; true } else false }
        return result
    }

    /** Todos los equipos que se anuncian durante [timeoutMs] (uno por equipo). */
    fun findAll(timeoutMs: Int): List<FoundPeer> {
        val found = LinkedHashMap<String, FoundPeer>()
        listen(timeoutMs) { b, ip -> found[b.hostDevice] = FoundPeer(b, ip); false }
        return found.values.toList()
    }

    /** Escucha avisos hasta [timeoutMs] o hasta que [onBeacon] devuelva true. */
    private fun listen(timeoutMs: Int, onBeacon: (ShopBeacon, String) -> Boolean) {
        runCatching {
            DatagramSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.broadcast = true
                socket.bind(InetSocketAddress(SyncProtocol.BEACON_PORT))
                val deadline = System.currentTimeMillis() + timeoutMs
                val buffer = ByteArray(512)
                while (System.currentTimeMillis() < deadline) {
                    socket.soTimeout = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(1)
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (e: SocketTimeoutException) {
                        return@use
                    }
                    val beacon = SyncProtocol.parseBeacon(String(packet.data, 0, packet.length, Charsets.UTF_8)) ?: continue
                    val ip = packet.address?.hostAddress ?: continue
                    if (onBeacon(beacon, ip)) return@use
                }
            }
        }
    }

    /** Difusión general y la de cada red a la que está conectado este equipo. */
    private fun targets(): List<InetAddress> = buildList {
        add(InetAddress.getByName("255.255.255.255"))
        runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }
                .mapNotNull { it.broadcast }
                .forEach { add(it) }
        }
    }.distinct()
}
