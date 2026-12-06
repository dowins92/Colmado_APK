package com.example.colmado.sync

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.colmado.data.ShopInvite
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncHost
import com.example.colmado.data.SyncProtocol
import com.example.colmado.data.androidDatabase
import com.example.colmado.platform.ShopHostState
import com.example.colmado.platform.ShopHostStatus
import com.example.colmado.platform.androidDeviceCode
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * «Tienda abierta» en el móvil de la dueña: mantiene el punto de acceso Wi-Fi y el servidor local
 * mientras dure la jornada, aunque se apague la pantalla (servicio en primer plano).
 */
class ShopHostService : Service() {
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var server: MiniHttpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        if (server != null || reservation != null) return START_NOT_STICKY // ya abierta
        update { it.copy(status = ShopHostStatus.Starting, log = emptyList()) }
        val useHotspot = intent?.getBooleanExtra(EXTRA_HOTSPOT, true) ?: true
        if (useHotspot) startHotspot() else startServer(ssid = null, password = null)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        server?.stop(); server = null
        runCatching { reservation?.close() }; reservation = null
        update { ShopHostState() }
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun startHotspot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return fail("Este móvil no puede crear un punto de acceso (necesita Android 8). Usa la Wi-Fi del local.")
        }
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        try {
            wifi.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = res
                    val (ssid, pass, security) = credentials(res)
                    startServer(ssid, pass, security)
                }

                override fun onFailed(reason: Int) {
                    fail(
                        when (reason) {
                            ERROR_INCOMPATIBLE_MODE -> "Apaga el punto de acceso del sistema (o la Wi-Fi compartida) y vuelve a intentarlo."
                            ERROR_TETHERING_DISALLOWED -> "Este móvil no permite crear un punto de acceso. Usa la Wi-Fi del local."
                            else -> "No se pudo crear el punto de acceso (código $reason). Prueba de nuevo o usa la Wi-Fi del local."
                        }
                    )
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: SecurityException) {
            fail("Falta el permiso para crear el punto de acceso.")
        } catch (e: IllegalStateException) {
            fail("Ya hay un punto de acceso activo. Apágalo y vuelve a intentarlo.")
        }
    }

    @Suppress("DEPRECATION")
    private fun credentials(res: WifiManager.LocalOnlyHotspotReservation): Triple<String?, String?, String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val c = res.softApConfiguration
            val ssid = if (Build.VERSION.SDK_INT >= 33) c.wifiSsid?.toString()?.trim('"') else c.ssid
            // 3 = solo WPA3-SAE; el modo de transición (2) también acepta WPA2
            Triple(ssid, c.passphrase, if (c.securityType == 3) "WPA3" else "WPA2")
        } else {
            Triple(res.wifiConfiguration?.SSID?.trim('"'), res.wifiConfiguration?.preSharedKey?.trim('"'), "WPA2")
        }

    private fun startServer(ssid: String?, password: String?, security: String? = null) = thread(name = "colmado-shop-start") {
        try {
            val db = androidDatabase(applicationContext)
            val code = androidDeviceCode(applicationContext)
            val engine = SyncEngine(db, code)
            engine.ensureSelf("Móvil principal")
            // Clave fija de la tienda: los móviles enlazados una vez se reconectan solos (sin volver a escanear)
            val token = engine.syncSecret() ?: storeToken(applicationContext)
            val host = SyncHost(engine, token, sleep = { Thread.sleep(it) })
            val seen = HashSet<String>()
            host.onActivity = { device, received ->
                val name = engine.devices().firstOrNull { it.code == device }?.name ?: device
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                // Se anota el primer contacto de cada móvil y los intercambios que traen cambios, no cada consulta
                val line = when {
                    received > 0 -> "$time · $name envió $received cambios"
                    seen.add(device) -> "$time · $name se conectó"
                    else -> null
                }
                update { it.copy(contacts = host.lastContact, log = if (line != null) (listOf(line) + it.log).take(30) else it.log) }
            }
            val http = MiniHttpServer(SyncProtocol.PORT) { op, body -> host.handle(op, body) }
            http.start()
            server = http
            // «Aquí estoy»: los móviles de venta de la misma red la encuentran solos
            LanBeacon.announce(com.example.colmado.data.ShopBeacon(engine.businessId(), SyncProtocol.PORT, code)) { server === http }
            // El punto de acceso puede tardar un momento en tener dirección
            var addresses = localAddresses()
            repeat(10) { if (addresses.isEmpty()) { Thread.sleep(300); addresses = localAddresses() } }
            if (addresses.isEmpty()) return@thread fail("No hay red Wi-Fi: conéctate a la Wi-Fi del local o crea el punto de acceso.")
            val invite = ShopInvite(ssid, password, addresses, SyncProtocol.PORT, token, engine.businessId(), code, security)
            update { it.copy(status = ShopHostStatus.Open(invite, hotspot = ssid != null)) }
        } catch (e: Exception) {
            fail("No se pudo abrir la tienda: ${e.message}")
        }
    }

    private fun fail(message: String) {
        update { it.copy(status = ShopHostStatus.Failed(message)) }
        server?.stop(); server = null
        runCatching { reservation?.close() }; reservation = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Tienda abierta", NotificationManager.IMPORTANCE_LOW))
        }
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Colmado: tienda abierta")
            .setContentText("Los móviles de las vendedoras se mantienen al día")
            .setOngoing(true)
            .setContentIntent(
                launch?.let {
                    android.app.PendingIntent.getActivity(this, 0, it, android.app.PendingIntent.FLAG_IMMUTABLE)
                }
            )
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    companion object {
        private const val CHANNEL = "colmado_tienda"
        private const val NOTIFICATION_ID = 41
        private const val EXTRA_HOTSPOT = "hotspot"

        /** Estado visible para la pantalla de la dueña. */
        val state = mutableStateOf(ShopHostState())

        private val lock = Any()
        private fun update(change: (ShopHostState) -> ShopHostState) = synchronized(lock) { state.value = change(state.value) }

        fun open(context: Context, hotspot: Boolean) {
            // Con la Wi-Fi del local, se vuelve a abrir sola al abrir Colmado
            prefs(context).edit().putBoolean(KEY_OPEN_LAN, !hotspot).apply()
            ContextCompat.startForegroundService(context, Intent(context, ShopHostService::class.java).putExtra(EXTRA_HOTSPOT, hotspot))
        }

        fun close(context: Context) {
            prefs(context).edit().putBoolean(KEY_OPEN_LAN, false).apply()
            context.stopService(Intent(context, ShopHostService::class.java))
            update { ShopHostState() }
        }

        /** Al abrir Colmado: si la tienda estaba abierta con la Wi-Fi del local, se vuelve a abrir. */
        fun resumeIfWasOpen(context: Context) {
            if (prefs(context).getBoolean(KEY_OPEN_LAN, false) && state.value.status == ShopHostStatus.Closed) runCatching { open(context, hotspot = false) }
        }

        /** Clave de la tienda: se crea una vez y se conserva (la llevan los QR y los móviles enlazados). */
        fun storeToken(context: Context): String {
            val p = prefs(context)
            return p.getString(KEY_TOKEN, null) ?: SyncProtocol.newToken().also { p.edit().putString(KEY_TOKEN, it).apply() }
        }

        private const val KEY_TOKEN = "token"
        private const val KEY_OPEN_LAN = "abierta_lan"
        private fun prefs(context: Context) = context.getSharedPreferences("colmado_tienda", Context.MODE_PRIVATE)

        /** Direcciones IPv4 locales (punto de acceso y Wi-Fi), primero las del punto de acceso. */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { iface -> listOf("ap", "swlan", "wlan").indexOfFirst { iface.name.startsWith(it) }.let { if (it < 0) 9 else it } }
                .flatMap { iface -> iface.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress } }
                .map { it.hostAddress!! }
                .distinct()
                .take(3)
        }.getOrDefault(emptyList())
    }
}
