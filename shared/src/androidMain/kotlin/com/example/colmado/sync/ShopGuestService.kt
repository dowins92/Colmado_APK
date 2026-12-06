package com.example.colmado.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.colmado.data.ShopInvite
import com.example.colmado.data.SyncAuthException
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncGuest
import com.example.colmado.data.androidDatabase
import com.example.colmado.data.nowMillis
import com.example.colmado.platform.ShopGuestState
import com.example.colmado.platform.ShopGuestStatus
import com.example.colmado.platform.androidDeviceCode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Móvil de la vendedora: se conecta a la tienda abierta, se une al negocio (la primera vez) y
 * después intercambia cambios en los dos sentidos durante la jornada, aunque la pantalla se apague.
 */
class ShopGuestService : Service() {
    @Volatile private var running = false
    private var worker: Thread? = null
    private var link: WifiLink? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        if (intent?.getBooleanExtra(EXTRA_AUTO, false) == true) {
            if (worker?.isAlive == true && autoMode) return START_NOT_STICKY // ya está sincronizando
            stopWorker()
            running = true
            autoMode = true
            worker = thread(name = "colmado-sincronizacion-total") { runAuto() }
            return START_NOT_STICKY
        }
        autoMode = false
        val qr = intent?.getStringExtra(EXTRA_QR)
        val joinName = intent?.getStringExtra(EXTRA_JOIN_NAME)
        val invite = qr?.let { ShopInvite.parse(it) }
        if (invite == null) {
            update { it.copy(status = ShopGuestStatus.Failed("Ese código no es de una tienda Colmado")) }
            stopSelf()
            return START_NOT_STICKY
        }
        stopWorker()
        running = true
        worker = thread(name = "colmado-guest") { runSession(invite, joinName) }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopWorker()
        update { ShopGuestState() }
        super.onDestroy()
    }

    private fun stopWorker() {
        running = false
        runCatching { link?.close() }
        link = null
        worker?.interrupt()
        worker = null
    }

    @Volatile private var autoMode = false

    /**
     * Sincronización total sin códigos: este móvil ya tiene los datos del negocio, así que busca en
     * la red los equipos del mismo negocio (PC, móvil de la dueña…) y sincroniza con todos.
     */
    private fun runAuto() {
        val code = androidDeviceCode(applicationContext)
        val engine = SyncEngine(androidDatabase(applicationContext), code)
        val name = "Móvil " + Build.MODEL
        val sync = com.example.colmado.data.PeerSync(engine, code, name) { ip, port ->
            val target = ShopInvite(null, null, listOf(ip), port, "", "", "", null)
            val transport = HttpTransport(null, target);
            { op: String, body: ByteArray -> transport.post(op, body) }
        }
        while (running) {
            try {
                if (!sync.ready) {
                    update { it.copy(status = ShopGuestStatus.Idle) }
                    Thread.sleep(15_000)
                    continue
                }
                val found = withMulticastLock { LanBeacon.findAll(3_000) }
                val peers = sync.peersOf(found)
                if (peers.isEmpty()) {
                    update { it.copy(status = ShopGuestStatus.Reconnecting("Buscando equipos del negocio en esta red…")) }
                    Thread.sleep(5_000)
                    continue
                }
                val results = sync.cycle(found)
                val ok = results.filter { it.summary.ok }
                if (ok.isEmpty()) {
                    update { it.copy(status = ShopGuestStatus.Reconnecting(results.firstOrNull()?.summary?.error ?: "No se pudo sincronizar. Reintentando…")) }
                    Thread.sleep(5_000)
                    continue
                }
                val received = ok.sumOf { it.summary.received }
                val sent = ok.sumOf { it.summary.sent }
                update {
                    val line = if (received > 0 || sent > 0) "${time()} · Enviados $sent, recibidos $received" else null
                    it.copy(
                        status = ShopGuestStatus.Connected(nowMillis(), received, sent, ok.map { r -> r.name }),
                        log = if (line != null) (listOf(line) + it.log).take(30) else it.log,
                    )
                }
                // Espera corta a novedades del primer equipo (así los cambios llegan casi al instante)
                runCatching { sync.guestFor(peers.first())?.waitForHost(10_000) }.onFailure { if (it is InterruptedException) return }
            } catch (e: InterruptedException) {
                return
            } catch (e: Exception) {
                update { it.copy(status = ShopGuestStatus.Reconnecting("Sin conexión. Reintentando…")) }
                try { Thread.sleep(5_000) } catch (ie: InterruptedException) { return }
            }
        }
    }

    /**
     * Enlace de la jornada. Si se pierde la tienda (cambió su dirección, se reinició el PC, se cortó
     * la Wi-Fi…), la busca en la red con sus avisos y se reconecta sola, sin volver a escanear.
     * Solo se rinde ante lo que no se arregla esperando: otro negocio o una clave distinta.
     */
    private fun runSession(start: ShopInvite, joinName: String?) {
        var invite = start
        var pendingJoin = joinName
        val code = androidDeviceCode(applicationContext)
        val engine = SyncEngine(androidDatabase(applicationContext), code)
        while (running) {
            try {
                update { it.copy(status = ShopGuestStatus.Working(if (invite.ssid != null) "Conectando al Wi-Fi de la tienda…" else "Conectando con la tienda…")) }
                val connected = WifiLink.connect(applicationContext, invite)
                runCatching { link?.close() }
                link = connected
                val transport = HttpTransport(connected.network, invite)
                val guest = SyncGuest(engine, code, invite) { op, body -> transport.post(op, body) }

                if (pendingJoin != null) {
                    update { it.copy(status = ShopGuestStatus.Working("Recibiendo los datos del negocio…")) }
                    val result = guest.join(pendingJoin)
                    if (!result.ok) return fail(result.error ?: "No se pudo importar")
                    pendingJoin = null
                    update { it.copy(status = ShopGuestStatus.Joined(result.applied), log = listOf("${time()} · Datos importados (${result.applied} registros)")) }
                } else if (engine.businessId() != invite.businessId) {
                    return fail("Ese código es de otro negocio")
                }

                // Jornada: intercambio, y espera a novedades de la tienda (o cada 10 s, para enviar lo de aquí)
                while (running) {
                    val summary = guest.sync()
                    if (!summary.ok) return fail(summary.error ?: "Error al sincronizar")
                    update {
                        val line = when {
                            summary.received > 0 && summary.sent > 0 -> "${time()} · Enviados ${summary.sent}, recibidos ${summary.received}"
                            summary.received > 0 -> "${time()} · Recibidos ${summary.received} cambios"
                            summary.sent > 0 -> "${time()} · Enviados ${summary.sent} cambios"
                            else -> null
                        }
                        it.copy(
                            status = ShopGuestStatus.Connected(nowMillis(), summary.received, summary.sent),
                            log = if (line != null) (listOf(line) + it.log).take(30) else it.log,
                        )
                    }
                    guest.waitForHost(10_000)
                }
            } catch (e: InterruptedException) {
                return // cerrado por el usuario
            } catch (e: SyncAuthException) {
                return fail("La tienda tiene otra clave (se reinició o se reconfiguró). Escanea su código de nuevo.")
            } catch (e: Exception) {
                if (!running) return
                // La primera vez (importar datos) el error se muestra tal cual
                if (pendingJoin != null) return fail(e.message ?: "No se pudo conectar con la tienda")
                update { it.copy(status = ShopGuestStatus.Reconnecting("Buscando la tienda en la red…")) }
                val found = try {
                    withMulticastLock { LanBeacon.find(15_000) { it.businessId == invite.businessId } }
                } catch (e: InterruptedException) {
                    return
                }
                if (found != null) {
                    val (beacon, ip) = found
                    // La tienda está en esta misma red: se usa su dirección nueva (y no su Wi-Fi propia)
                    invite = invite.copy(ssid = null, password = null, addresses = (listOf(ip) + invite.addresses).distinct().take(4), port = beacon.port)
                    prefs(this).edit().putString(KEY_QR, invite.toQr()).apply()
                } else {
                    try { Thread.sleep(5_000) } catch (e: InterruptedException) { return }
                }
            }
        }
    }

    /** Android filtra los avisos de difusión para ahorrar batería: se permiten mientras se busca. */
    private fun <T> withMulticastLock(block: () -> T): T {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        val lock = wifi.createMulticastLock("colmado-busca-tienda").apply { setReferenceCounted(false) }
        runCatching { lock.acquire() }
        try {
            return block()
        } finally {
            runCatching { lock.release() }
        }
    }

    private fun fail(message: String) {
        update { it.copy(status = ShopGuestStatus.Failed(message)) }
        // Un fallo definitivo (código caducado, otro negocio…) exige volver a escanear
        prefs(this).edit().putBoolean(KEY_ACTIVE, false).apply()
        running = false
        runCatching { link?.close() }
        link = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun time() = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Enlace con la tienda", NotificationManager.IMPORTANCE_LOW))
        }
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Colmado: enlazado con la tienda")
            .setContentText("Tus ventas y la mercancía se mantienen al día")
            .setOngoing(true)
            .setContentIntent(launch?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) })
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    companion object {
        private const val CHANNEL = "colmado_enlace"
        private const val NOTIFICATION_ID = 42
        private const val EXTRA_QR = "qr"
        private const val EXTRA_JOIN_NAME = "joinName"
        private const val EXTRA_AUTO = "auto"

        /** Sincronización total sin códigos (el móvil ya tiene los datos del negocio). */
        fun startAuto(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ShopGuestService::class.java).putExtra(EXTRA_AUTO, true))
        }

        /** ¿Este móvil ya tiene los datos de un negocio (puede sincronizar sin códigos)? */
        fun canSyncAutomatically(context: Context): Boolean = runCatching {
            SyncEngine(androidDatabase(context.applicationContext), androidDeviceCode(context.applicationContext)).syncSecret() != null
        }.getOrDefault(false)

        val state = mutableStateOf(ShopGuestState())

        private val lock = Any()
        private fun update(change: (ShopGuestState) -> ShopGuestState) = synchronized(lock) { state.value = change(state.value) }

        /** [joinName] != null: «Importar datos» (unirse); null: enlazarse para la jornada. */
        fun start(context: Context, qr: String, joinName: String?) {
        prefs(context).edit().putString(KEY_QR, qr).putBoolean(KEY_ACTIVE, true).apply()
            update { ShopGuestState(ShopGuestStatus.Working("Preparando…")) }
            val intent = Intent(context, ShopGuestService::class.java).putExtra(EXTRA_QR, qr)
            if (joinName != null) intent.putExtra(EXTRA_JOIN_NAME, joinName)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
        prefs(context).edit().putBoolean(KEY_ACTIVE, false).apply()
            context.stopService(Intent(context, ShopGuestService::class.java))
            update { ShopGuestState() }
        }

        fun reportScanFailure(message: String) = update { ShopGuestState(ShopGuestStatus.Failed(message)) }

        /** Al abrir la app: si la vendedora estaba enlazada a la tienda de la jornada, se reconecta sola. */
        /** ¿Este móvil se unió alguna vez a una tienda (escaneó su código)? */
        fun hasJoined(context: Context): Boolean = prefs(context).getString(KEY_QR, null) != null

        fun resumeIfActive(context: Context) {
            // Con los datos del negocio: sincronización total automática con los equipos de la red
            if (canSyncAutomatically(context)) { if (state.value.status == ShopGuestStatus.Idle) runCatching { startAuto(context) }; return }
            val p = prefs(context)
            val qr = p.getString(KEY_QR, null) ?: return
            if (p.getBoolean(KEY_ACTIVE, false) && state.value.status == ShopGuestStatus.Idle) {
                runCatching { start(context, qr, joinName = null) }
            }
        }

        private const val KEY_QR = "qr"
        private const val KEY_ACTIVE = "active"
        private fun prefs(context: Context) = context.getSharedPreferences("colmado_enlace", Context.MODE_PRIVATE)
    }
}
