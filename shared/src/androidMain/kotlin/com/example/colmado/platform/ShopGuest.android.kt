package com.example.colmado.platform

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.colmado.data.ShopInvite
import com.example.colmado.sync.ShopGuestService
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
actual fun rememberShopGuest(): ShopGuestController? {
    val context = LocalContext.current
    // Nombre con el que se une este móvil (null = solo enlazarse para la jornada). Se guarda por si
    // Android recrea la pantalla mientras la cámara está abierta.
    var pendingJoinName by rememberSaveable { mutableStateOf<String?>(null) }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult // cancelado
        if (ShopInvite.parse(text) == null) {
            ShopGuestService.reportScanFailure("Ese código no es de una tienda Colmado. Escanea el que muestra el móvil de la dueña.")
        } else {
            ShopGuestService.start(context, text, pendingJoinName)
        }
    }

    fun launchScanner() = scanner.launch(
        ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("Apunta al código que muestra el móvil de la dueña")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
    )

    fun scan() {
        // Sin Wi-Fi encendido no hay forma de llegar a la tienda, y desde Android 10 la app no puede encenderlo
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifi.isWifiEnabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) }
                ShopGuestService.reportScanFailure("El Wi-Fi de este móvil está apagado. Actívalo en el panel que se abrió y vuelve a pulsar «Escanear código».")
                return
            }
            @Suppress("DEPRECATION")
            wifi.isWifiEnabled = true
        }
        launchScanner()
    }

    return remember {
        object : ShopGuestController {
            override val state: State<ShopGuestState> = ShopGuestService.state
            override fun scanAndJoin(deviceName: String) { pendingJoinName = deviceName.ifBlank { "Móvil de venta" }; scan() }
            override fun scanAndConnect() { pendingJoinName = null; scan() }
            override fun disconnect() = ShopGuestService.stop(context)
            override val isShopGuestDevice: Boolean get() = ShopGuestService.hasJoined(context)
        }
    }
}

@Composable
actual fun rememberShopOnNetwork(businessId: String?): Boolean {
    val context = LocalContext.current
    var found by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(businessId) {
        if (businessId == null) { found = false; return@LaunchedEffect }
        while (true) {
            found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val lock = wifi.createMulticastLock("colmado-detecta-tienda").apply { setReferenceCounted(false) }
                runCatching { lock.acquire() }
                try {
                    com.example.colmado.sync.LanBeacon.find(4_000) { it.businessId == businessId } != null
                } finally {
                    runCatching { lock.release() }
                }
            }
            kotlinx.coroutines.delay(if (found) 20_000 else 6_000)
        }
    }
    return found
}
