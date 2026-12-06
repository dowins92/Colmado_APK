package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import com.example.colmado.data.ShopInvite
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncHost
import com.example.colmado.data.SyncProtocol
import com.example.colmado.data.desktopDatabase
import com.example.colmado.sync.MiniHttpServer
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * «Tienda abierta» en el PC: el PC es el centro del negocio. Abre un servidor en la red del local
 * y muestra el QR; los móviles (la dueña y las vendedoras) lo escanean y se mantienen al día.
 * Si Windows pregunta por el firewall, hay que permitir el acceso en redes privadas.
 */
object DesktopShopHost : ShopHostController {
    private val mutable = mutableStateOf(ShopHostState())
    override val state: State<ShopHostState> = mutable
    override val supportsHotspot: Boolean = false
    private var server: MiniHttpServer? = null
    private val lock = Any()

    private fun update(change: (ShopHostState) -> ShopHostState) = synchronized(lock) { mutable.value = change(mutable.value) }

    override fun open(hotspot: Boolean) {
        if (server != null) return
        prefs.putBoolean("cerrada_a_mano", false)
        update { it.copy(status = ShopHostStatus.Starting, log = emptyList()) }
        thread(name = "colmado-tienda-pc", isDaemon = true) {
            try {
                val code = desktopDeviceCode()
                val engine = SyncEngine(desktopDatabase(), code)
                engine.ensureSelf("PC de la tienda")
                val token = engine.syncSecret() ?: storeToken()
                val host = SyncHost(engine, token, sleep = { Thread.sleep(it) })
                val seen = HashSet<String>()
                host.onActivity = { device, received ->
                    val name = engine.devices().firstOrNull { it.code == device }?.name ?: device
                    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                    val line = when {
                        received > 0 -> "$time · $name envió $received cambios"
                        seen.add(device) -> "$time · $name se conectó"
                        else -> null
                    }
                    update { it.copy(contacts = it.contacts + host.lastContact, log = if (line != null) (listOf(line) + it.log).take(30) else it.log) }
                }
                val addresses = localAddresses()
                if (addresses.isEmpty()) return@thread fail("Este PC no está conectado a ninguna red. Conéctalo a la Wi-Fi o al cable del local.")
                val http = MiniHttpServer(SyncProtocol.PORT) { op, body -> host.handle(op, body) }
                http.start()
                server = http
                // «Aquí estoy»: los móviles de la misma red la encuentran solos
                com.example.colmado.sync.LanBeacon.announce(com.example.colmado.data.ShopBeacon(engine.businessId(), SyncProtocol.PORT, code)) { server === http }
                val invite = ShopInvite(null, null, addresses, SyncProtocol.PORT, token, engine.businessId(), code, null)
                update { it.copy(status = ShopHostStatus.Open(invite, hotspot = false)) }
            } catch (e: java.net.BindException) {
                fail("El puerto ${SyncProtocol.PORT} está ocupado: ¿hay otra Colmado abierta en este PC?")
            } catch (e: Exception) {
                fail("No se pudo abrir la tienda: ${e.message}")
            }
        }
    }

    override fun close() {
        // Solo queda cerrada si la cierra la dueña; si no, se abre sola al abrir Colmado
        prefs.putBoolean("cerrada_a_mano", true)
        server?.stop(); server = null
        update { ShopHostState() }
    }

    private val prefs = java.util.prefs.Preferences.userRoot().node("colmado/tienda")

    /** Clave fija de la tienda: los móviles enlazados una vez se reconectan solos. */
    private fun storeToken(): String = prefs.get("token", null) ?: SyncProtocol.newToken().also { prefs.put("token", it) }

    /**
     * El PC es el centro del negocio: la tienda se abre sola en cuanto el negocio está configurado
     * (y se reintenta si no había red), salvo que la dueña la haya cerrado a mano.
     */
    fun autoOpen() {
        if (server != null || prefs.getBoolean("cerrada_a_mano", false)) return
        if (state.value.status == ShopHostStatus.Starting) return
        val configured = runCatching { com.example.colmado.data.UserService(desktopDatabase(), desktopDeviceCode()).hasAdmin() }.getOrDefault(false)
        if (configured) open(hotspot = false)
    }

    /** Equipos con los que el PC acaba de sincronizar como cliente (cuentan como conectados). */
    fun notePeers(devices: List<String>) {
        if (devices.isEmpty()) return
        val now = com.example.colmado.data.nowMillis()
        update { s -> s.copy(contacts = s.contacts + devices.associateWith { now }) }
    }

    private fun fail(message: String) {
        server?.stop(); server = null
        update { it.copy(status = ShopHostStatus.Failed(message)) }
    }

    /**
     * Direcciones IPv4 de la red local, sin adaptadores virtuales (VirtualBox, Hyper-V, VPN…):
     * primero las de Wi-Fi, luego las de cable.
     */
    fun localAddresses(): List<String> = runCatching {
        val virtual = Regex("virtual|vmware|hyper-v|vethernet|vbox|loopback|tap|tun|vpn|docker|wsl|bluetooth", RegexOption.IGNORE_CASE)
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && !virtual.containsMatchIn(it.displayName.orEmpty() + " " + it.name) }
            .sortedBy { iface ->
                val n = (iface.displayName.orEmpty() + " " + iface.name).lowercase()
                when { "wi-fi" in n || "wireless" in n || "wlan" in n || "802.11" in n -> 0; "ethernet" in n || n.startsWith("eth") -> 1; else -> 2 }
            }
            .flatMap { iface -> iface.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress } }
            .map { it.hostAddress!! }
            .distinct()
            .take(3)
    }.getOrDefault(emptyList())
}

@Composable
actual fun rememberShopHost(): ShopHostController? = DesktopShopHost
