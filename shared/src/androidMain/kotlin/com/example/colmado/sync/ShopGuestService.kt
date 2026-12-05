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

    private fun runSession(invite: ShopInvite, joinName: String?) {
        try {
            update { it.copy(status = ShopGuestStatus.Working("Conectando al Wi-Fi de la tienda…")) }
            val connected = WifiLink.connect(applicationContext, invite)
            link = connected
            val code = androidDeviceCode(applicationContext)
            val engine = SyncEngine(androidDatabase(applicationContext), code)
            val transport = HttpTransport(connected.network, invite)
            val guest = SyncGuest(engine, code, invite) { op, body -> transport.post(op, body) }

            if (joinName != null) {
                update { it.copy(status = ShopGuestStatus.Working("Recibiendo los datos del negocio…")) }
                val result = guest.join(joinName)
                if (!result.ok) return fail(result.error ?: "No se pudo importar")
                update { it.copy(status = ShopGuestStatus.Joined(result.applied), log = listOf("${time()} · Datos importados (${result.applied} registros)")) }
            } else if (engine.businessId() != invite.businessId) {
                return fail("Ese código es de otro negocio")
            }

            // Jornada: intercambio, y espera a novedades de la dueña (o cada 10 s, para enviar lo de aquí)
            while (running) {
                val summary = guest.sync()
                if (summary.ok) {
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
                } else {
                    return fail(summary.error ?: "Error al sincronizar")
                }
                try {
                    guest.waitForHost(10_000)
                } catch (e: SyncAuthException) {
                    return fail("La tienda se volvió a abrir con otro código: escanéalo de nuevo")
                } catch (e: Exception) {
                    if (!running) break
                    update { it.copy(status = ShopGuestStatus.Reconnecting("Sin conexión con la tienda. Reintentando…")) }
                    Thread.sleep(5_000)
                }
            }
        } catch (e: InterruptedException) {
            // cerrado por el usuario
        } catch (e: SyncAuthException) {
            fail("El código ya no es válido: la tienda se cerró o se volvió a abrir. Escanea el nuevo.")
        } catch (e: Exception) {
            if (running) fail(e.message ?: "No se pudo conectar con la tienda")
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
