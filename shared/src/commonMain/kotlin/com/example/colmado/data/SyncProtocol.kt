package com.example.colmado.data

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Invitación que muestra el móvil de la dueña en un QR: cómo conectarse (Wi-Fi y dirección) y el
 * token secreto de la sesión, que cifra todos los mensajes.
 *
 * @param ssid y [password] del punto de acceso; null si los dos móviles usan la Wi-Fi del local.
 */
data class ShopInvite(
    val ssid: String?,
    val password: String?,
    val addresses: List<String>,
    val port: Int,
    val token: String,
    val businessId: String,
    val hostDevice: String,
    /** "WPA2" o "WPA3" (cómo protege el punto de acceso su contraseña); null = WPA2. */
    val security: String? = null,
) {
    fun toQr(): String = PREFIX + SyncJson.encode(
        mapOf(
            "ssid" to ssid, "pass" to password, "ips" to addresses, "port" to port.toLong(),
            "token" to token, "biz" to businessId, "host" to hostDevice, "sec" to security,
        )
    )

    companion object {
        const val PREFIX = "COLMADO-SYNC1:"

        /** null si el texto no es una invitación de Colmado. */
        fun parse(qr: String): ShopInvite? {
            if (!qr.startsWith(PREFIX)) return null
            @Suppress("UNCHECKED_CAST")
            val m = runCatching { SyncJson.decode(qr.removePrefix(PREFIX)) as Map<String, Any?> }.getOrNull() ?: return null
            return runCatching {
                ShopInvite(
                    ssid = m["ssid"] as String?, password = m["pass"] as String?,
                    addresses = (m["ips"] as List<*>).map { it as String }, port = (m["port"] as Long).toInt(),
                    token = m["token"] as String, businessId = m["biz"] as String, hostDevice = m["host"] as String,
                    security = m["sec"] as String?,
                )
            }.getOrNull()
        }
    }
}

/** Aviso de una tienda abierta en la red local: de qué negocio es y en qué puerto escucha. */
data class ShopBeacon(val businessId: String, val port: Int, val hostDevice: String)

object SyncProtocol {
    const val PORT = 8765

    /** Puerto UDP en el que la tienda abierta se anuncia a los móviles de la misma red. */
    const val BEACON_PORT = 8766
    private const val BEACON_PREFIX = "COLMADO-TIENDA1"

    /** Texto del aviso (sin secretos: la clave de la tienda nunca viaja por aquí). */
    fun beacon(b: ShopBeacon): String = "$BEACON_PREFIX|${b.businessId}|${b.port}|${b.hostDevice}"

    fun parseBeacon(text: String): ShopBeacon? {
        val p = text.trim().split('|')
        if (p.size != 4 || p[0] != BEACON_PREFIX) return null
        return ShopBeacon(p[1].ifBlank { return null }, p[2].toIntOrNull() ?: return null, p[3])
    }

    /** Token aleatorio de la sesión (128 bits), apto para un QR. */
    @OptIn(ExperimentalEncodingApi::class)
    fun newToken(): String = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(SyncCrypto.randomBytes(16))

    fun keyFor(token: String): ByteArray = SyncCrypto.sha256("colmado-sync:$token".encodeToByteArray())

    /**
     * [compress]: el texto va comprimido (gzip) dentro del cifrado. Lo usa la nube: así los paquetes grandes caben
     * en los límites del servidor y gastan menos datos. Por la Wi-Fi del local no hace falta.
     */
    fun seal(key: ByteArray, message: Map<String, Any?>, compress: Boolean = false): ByteArray {
        val text = SyncJson.encode(message).encodeToByteArray()
        return SyncCrypto.seal(key, if (compress) CloudNet.gzip(text) else text)
    }

    @Suppress("UNCHECKED_CAST")
    fun open(key: ByteArray, body: ByteArray): Map<String, Any?> {
        val plain = SyncCrypto.open(key, body)
        // gzip empieza por 1f 8b; un JSON nunca empieza así
        val text = if (plain.size > 2 && plain[0] == 0x1f.toByte() && plain[1] == 0x8b.toByte()) CloudNet.gunzip(plain) else plain
        return SyncJson.decode(text.decodeToString()) as Map<String, Any?>
    }
}

/** El mensaje no se pudo descifrar: quien llama no tiene el token del QR. */
class SyncAuthException : Exception("Mensaje no autorizado")

/**
 * Lado de la dueña: atiende a los móviles de las vendedoras.
 * - hello: estado del negocio y cursores.
 * - join: registra el móvil y le entrega la copia completa del negocio.
 * - sync: aplica los cambios de la vendedora y le devuelve los de aquí, en un solo viaje.
 * - wait: espera hasta que haya cambios nuevos aquí (para que lleguen al momento).
 */
@OptIn(ExperimentalAtomicApi::class)
class SyncHost(
    private val engine: SyncEngine,
    token: String,
    private val sleep: (Long) -> Unit = {},
    private val clock: () -> Long = ::nowMillis,
) {
    private val key = SyncProtocol.keyFor(token)
    private val contacts = AtomicReference<Map<String, Long>>(emptyMap())

    /** Último contacto de cada móvil (código → hora), para la pantalla de la dueña. */
    val lastContact: Map<String, Long> get() = contacts.load()

    /** Se avisa tras cada intercambio (código del móvil, cambios recibidos de él). */
    var onActivity: ((device: String, received: Int) -> Unit)? = null

    fun handle(op: String, body: ByteArray): ByteArray {
        val request = try { SyncProtocol.open(key, body) } catch (e: Exception) { throw SyncAuthException() }
        val device = request["device"] as? String ?: return SyncProtocol.seal(key, mapOf("error" to "Falta el dispositivo"))
        val response: Map<String, Any?> = try {
            touch(device)
            when (op) {
                "hello" -> {
                    // Un equipo del mismo negocio (conoce la clave) que aún no estaba registrado aquí: se registra solo
                    if (engine.devices().none { it.code == device }) {
                        (request["name"] as? String)?.takeIf { it.isNotBlank() }?.let { engine.registerDevice(device, it.take(40)) }
                    }
                    mapOf(
                    "business" to engine.businessId(),
                    "host" to engine.deviceNumber(),
                    "registered" to (engine.devices().any { it.code == device }),
                    "received" to engine.receivedFrom(device),
                    "seq" to engine.currentSeq(),
                )
                }
                "join" -> {
                    val name = request["name"] as? String ?: "Móvil"
                    engine.ensureSelf("Móvil principal")
                    val number = engine.registerDevice(device, name)
                    onActivity?.invoke(device, 0)
                    mapOf("number" to number, "full" to engine.exportAll().toJson())
                }
                "sync" -> {
                    if (engine.devices().none { it.code == device }) {
                        mapOf("error" to "Este móvil no está unido al negocio")
                    } else {
                        val incoming = (request["changes"] as? String)?.let { Changeset.fromJson(it) }
                        val applied = incoming?.let { engine.apply(it) }
                        if (applied != null && !applied.ok) {
                            mapOf("error" to applied.error)
                        } else {
                            onActivity?.invoke(device, applied?.applied ?: 0)
                            val since = request["since"] as? Long ?: 0
                            mapOf(
                                "changes" to engine.exportChanges(since).toJson(),
                                "applied" to (applied?.applied ?: 0).toLong(),
                                "conflicts" to (applied?.conflicts ?: 0).toLong(),
                            )
                        }
                    }
                }
                "wait" -> {
                    val since = request["since"] as? Long ?: 0
                    val timeout = (request["timeoutMs"] as? Long ?: 25_000).coerceIn(0, 60_000)
                    var waited = 0L
                    while (engine.currentSeq() <= since && waited < timeout) { sleep(500); waited += 500 }
                    mapOf("seq" to engine.currentSeq())
                }
                else -> mapOf("error" to "Operación desconocida: $op")
            }
        } catch (e: Exception) {
            mapOf("error" to (e.message ?: "Error en el móvil principal"))
        }
        return SyncProtocol.seal(key, response)
    }

    private fun touch(device: String) {
        val now = clock()
        while (true) {
            val prev = contacts.load()
            if (contacts.compareAndSet(prev, prev + (device to now))) return
        }
    }
}

/** Resumen de un intercambio, para mostrar al usuario. */
data class SyncSummary(val sent: Int, val received: Int, val conflicts: Int, val error: String? = null) {
    val ok: Boolean get() = error == null
}

/**
 * Lado de la vendedora: se une al negocio y sincroniza con el móvil de la dueña.
 * [transport] envía un mensaje cifrado a la operación indicada y devuelve la respuesta cifrada.
 */
class SyncGuest(
    private val engine: SyncEngine,
    private val deviceCode: String,
    private val invite: ShopInvite,
    /** Nombre con el que este equipo se registra en los demás (si aún no lo conocen). */
    private val deviceName: String? = null,
    /** Datos que viajan en cada mensaje (p. ej. la licencia del equipo, que pide la nube). */
    private val extra: Map<String, Any?> = emptyMap(),
    /**
     * Con la nube: como mucho estas filas por mensaje, en los dos sentidos, y los mensajes comprimidos (el
     * servidor limita el tamaño de cada petición). null: todo de una vez, como por la Wi-Fi del local.
     */
    private val pageRows: Int? = null,
    private val transport: (op: String, body: ByteArray) -> ByteArray,
) {
    private val key = SyncProtocol.keyFor(invite.token)

    private fun call(op: String, payload: Map<String, Any?>): Map<String, Any?> {
        val response = SyncProtocol.open(key, transport(op, SyncProtocol.seal(key, extra + payload + ("device" to deviceCode), compress = pageRows != null)))
        (response["error"] as? String)?.let { throw SyncRemoteException(it) }
        return response
    }

    /** «Unirse a un negocio existente»: recibe la copia completa y el número de este móvil. */
    fun join(name: String): ApplyResult = try {
        val response = call("join", mapOf("name" to name))
        engine.joinBusiness(Changeset.fromJson(response["full"] as String))
    } catch (e: SyncRemoteException) {
        ApplyResult(0, 0, 0, e.message)
    }

    /** Intercambio completo en los dos sentidos: envía lo de aquí y recibe lo de la dueña. */
    fun sync(): SyncSummary = try {
        val hello = call("hello", if (deviceName != null) mapOf("name" to deviceName) else emptyMap())
        when {
            hello["business"] != engine.businessId() -> SyncSummary(0, 0, 0, "Ese móvil es de otro negocio")
            hello["registered"] != true -> SyncSummary(0, 0, 0, "Este móvil aún no está unido al negocio")
            pageRows != null -> syncInPages(hello["received"] as Long, pageRows)
            else -> {
                val outgoing = engine.exportChanges(hello["received"] as Long)
                val response = call("sync", mapOf("since" to engine.receivedFrom(invite.hostDevice), "changes" to outgoing.toJson()))
                val result = engine.apply(Changeset.fromJson(response["changes"] as String))
                SyncSummary(
                    sent = outgoing.rowCount,
                    received = result.applied,
                    conflicts = result.conflicts + (response["conflicts"] as Long).toInt(),
                    error = result.error,
                )
            }
        }
    } catch (e: SyncRemoteException) {
        SyncSummary(0, 0, 0, e.message)
    }

    /**
     * Intercambio por trozos: sube lo de aquí en partes de [rows] filas y baja lo de la nube página a página
     * (la nube dice «more» mientras queden). Si se corta a medias, el siguiente intercambio sigue donde quedó.
     */
    private fun syncInPages(received: Long, rows: Int): SyncSummary {
        val parts = engine.exportChanges(received).split(rows, received)
        var sent = 0; var got = 0; var conflicts = 0
        var i = 0
        var more = true
        var rounds = 0
        while ((i < parts.size || more) && rounds++ < 100_000) {
            val part = parts.getOrNull(i++)
            val payload = buildMap<String, Any?> {
                put("since", engine.receivedFrom(invite.hostDevice))
                put("maxRows", rows.toLong())
                if (part != null) put("changes", part.toJson())
            }
            val response = call("sync", payload)
            val result = engine.apply(Changeset.fromJson(response["changes"] as String))
            sent += part?.rowCount ?: 0
            got += result.applied
            conflicts += result.conflicts + ((response["conflicts"] as? Long) ?: 0).toInt()
            if (!result.ok) return SyncSummary(sent, got, conflicts, result.error)
            more = response["more"] == true
        }
        return SyncSummary(sent, got, conflicts)
    }

    /** Espera (como mucho [timeoutMs]) a que la dueña tenga cambios nuevos; devuelve su último cambio. */
    fun waitForHost(timeoutMs: Long = 25_000): Long {
        val since = engine.receivedFrom(invite.hostDevice)
        return call("wait", mapOf("since" to since, "timeoutMs" to timeoutMs))["seq"] as Long
    }
}

class SyncRemoteException(message: String) : Exception(message)
