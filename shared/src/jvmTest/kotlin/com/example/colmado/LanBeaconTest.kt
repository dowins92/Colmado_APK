package com.example.colmado

import com.example.colmado.data.ShopBeacon
import com.example.colmado.data.SyncProtocol
import com.example.colmado.sync.LanBeacon
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** La tienda se anuncia en la red y el móvil la encuentra (solo la de su negocio). */
class LanBeaconTest {
    @Test
    fun elAvisoSeLeeYNoLlevaLaClave() {
        val b = ShopBeacon("negocio-1", 8765, "CLM-PC00")
        val text = SyncProtocol.beacon(b)
        assertEquals(b, SyncProtocol.parseBeacon(text))
        assertNull(SyncProtocol.parseBeacon("otra cosa"))
        assertEquals(4, text.split('|').size) // prefijo, negocio, puerto, equipo: sin token
    }

    @Test
    fun elMovilEncuentraLaTiendaDeSuNegocio() {
        val sender = thread {
            Thread.sleep(400)
            DatagramSocket().use { s ->
                listOf(ShopBeacon("otro-negocio", 9000, "X"), ShopBeacon("negocio-1", 8765, "CLM-PC00")).forEach { b ->
                    val data = SyncProtocol.beacon(b).encodeToByteArray()
                    s.send(DatagramPacket(data, data.size, InetAddress.getLoopbackAddress(), SyncProtocol.BEACON_PORT))
                    Thread.sleep(100)
                }
            }
        }
        val found = LanBeacon.find(5_000) { it.businessId == "negocio-1" }
        sender.join()
        assertEquals("negocio-1", found!!.first.businessId)
        assertEquals("127.0.0.1", found.second)
    }
}
