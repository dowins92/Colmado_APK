package com.example.colmado.data

/** Un equipo encontrado en la red: su aviso y la dirección desde la que llegó. */
data class FoundPeer(val beacon: ShopBeacon, val ip: String)

/** Resultado de sincronizar con un equipo. */
data class PeerResult(val device: String, val name: String, val summary: SyncSummary)

/**
 * Sincronización total en la red local: este equipo intercambia cambios con cada equipo del mismo
 * negocio que se anuncia (PC, móvil de la dueña, otro PC…). Se identifican con la clave del negocio,
 * así que no hace falta escanear nada. Los cambios recibidos de uno se reenvían a los demás.
 */
class PeerSync(
    private val engine: SyncEngine,
    private val deviceCode: String,
    private val deviceName: String,
    private val transportFor: (ip: String, port: Int) -> (op: String, body: ByteArray) -> ByteArray,
) {
    /** ¿Puede sincronizar sin códigos? (tiene los datos del negocio) */
    val ready: Boolean get() = engine.syncSecret() != null

    fun businessId(): String? = runCatching { engine.businessId() }.getOrNull()

    /** Los equipos del negocio entre los encontrados (sin contarse a sí mismo). */
    fun peersOf(found: List<FoundPeer>): List<FoundPeer> {
        val business = businessId() ?: return emptyList()
        return found.filter { it.beacon.businessId == business && it.beacon.hostDevice != deviceCode }.distinctBy { it.beacon.hostDevice }
    }

    fun guestFor(peer: FoundPeer): SyncGuest? {
        val secret = engine.syncSecret() ?: return null
        val invite = ShopInvite(null, null, listOf(peer.ip), peer.beacon.port, secret, peer.beacon.businessId, peer.beacon.hostDevice, null)
        return SyncGuest(engine, deviceCode, invite, deviceName, transport = transportFor(peer.ip, peer.beacon.port))
    }

    /** Un intercambio con cada equipo del negocio encontrado. */
    fun cycle(found: List<FoundPeer>): List<PeerResult> = peersOf(found).mapNotNull { peer ->
        val guest = guestFor(peer) ?: return@mapNotNull null
        val summary = try { guest.sync() } catch (e: SyncAuthException) {
            SyncSummary(0, 0, 0, "Ese equipo tiene otra clave del negocio")
        } catch (e: Exception) {
            SyncSummary(0, 0, 0, e.message ?: "Sin conexión")
        }
        val name = engine.devices().firstOrNull { it.code == peer.beacon.hostDevice }?.name ?: "Equipo"
        PeerResult(peer.beacon.hostDevice, name, summary)
    }
}
