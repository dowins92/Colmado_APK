package com.example.colmado.sync

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import com.example.colmado.data.ShopInvite
import com.example.colmado.data.SyncAuthException
import java.io.Closeable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Conexión del móvil de la vendedora al Wi-Fi de la tienda. Desde Android 10 se pide una red
 * concreta (Android muestra una vez «¿Conectar?»); antes se añade la red a la configuración.
 * [network] es la red por la que hay que hablar con la dueña (null = la red normal del móvil).
 */
class WifiLink private constructor(val network: Network?, private val release: () -> Unit) : Closeable {
    override fun close() = release()

    companion object {
        /** Bloquea hasta conectarse (o falla con un mensaje para el usuario). */
        fun connect(context: Context, invite: ShopInvite, timeoutMs: Int = 60_000): WifiLink {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wifi.isWifiEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                throw IOException("El Wi-Fi de este móvil está apagado. Actívalo y vuelve a escanear el código.")
            }
            val ssid = invite.ssid ?: return WifiLink(null) {} // la tienda usa la Wi-Fi del local
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) connectQ(context, ssid, invite, timeoutMs)
            else connectLegacy(context, ssid, invite.password, timeoutMs)
        }

        @SuppressLint("NewApi")
        private fun connectQ(context: Context, ssid: String, invite: ShopInvite, timeoutMs: Int): WifiLink {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val specifier = WifiNetworkSpecifier.Builder().setSsid(ssid).apply {
                val pass = invite.password ?: return@apply
                if (invite.security == "WPA3") setWpa3Passphrase(pass) else setWpa2Passphrase(pass)
            }.build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) // el punto de acceso no da internet
                .setNetworkSpecifier(specifier)
                .build()
            val latch = CountDownLatch(1)
            var network: Network? = null
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: Network) { network = n; latch.countDown() }
                override fun onUnavailable() { latch.countDown() }
            }
            cm.requestNetwork(request, callback, timeoutMs)
            latch.await(timeoutMs + 5_000L, TimeUnit.MILLISECONDS)
            val connected = network ?: run {
                runCatching { cm.unregisterNetworkCallback(callback) }
                throw IOException("No se pudo conectar al Wi-Fi de la tienda. Acércate al móvil de la dueña y acepta la conexión.")
            }
            return WifiLink(connected) { runCatching { cm.unregisterNetworkCallback(callback) } }
        }

        @Suppress("DEPRECATION")
        @SuppressLint("MissingPermission")
        private fun connectLegacy(context: Context, ssid: String, password: String?, timeoutMs: Int): WifiLink {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wifi.isWifiEnabled) wifi.isWifiEnabled = true
            val config = WifiConfiguration().apply {
                SSID = "\"$ssid\""
                if (password != null) preSharedKey = "\"$password\"" else allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
            }
            val id = wifi.addNetwork(config)
            if (id == -1 || !wifi.enableNetwork(id, true)) throw IOException("No se pudo conectar al Wi-Fi de la tienda.")
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val info = cm.activeNetworkInfo
                if (info != null && info.isConnected && info.type == ConnectivityManager.TYPE_WIFI) {
                    return WifiLink(null) { runCatching { wifi.removeNetwork(id) } }
                }
                Thread.sleep(500)
            }
            runCatching { wifi.removeNetwork(id) }
            throw IOException("No se pudo conectar al Wi-Fi de la tienda.")
        }
    }
}

/** Envía mensajes cifrados a la dueña por HTTP, probando cada dirección del QR. */
class HttpTransport(private val network: Network?, private val invite: ShopInvite) {
    private var preferred: String? = null

    fun post(op: String, body: ByteArray): ByteArray {
        val addresses = listOfNotNull(preferred) + invite.addresses.filter { it != preferred }
        var last: Exception? = null
        for (ip in addresses) {
            try {
                val url = URL("http://$ip:${invite.port}/$op")
                val conn = (network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection
                conn.connectTimeout = 5_000
                conn.readTimeout = 70_000 // la operación «wait» puede tardar
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/octet-stream")
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
                when (val code = conn.responseCode) {
                    200 -> return conn.inputStream.use { it.readBytes() }.also { preferred = ip }
                    403 -> throw SyncAuthException()
                    else -> throw IOException("La tienda respondió con un error ($code)")
                }
            } catch (e: SyncAuthException) {
                throw e
            } catch (e: Exception) {
                last = e
            }
        }
        throw IOException("No hay conexión con el móvil de la dueña", last)
    }
}
