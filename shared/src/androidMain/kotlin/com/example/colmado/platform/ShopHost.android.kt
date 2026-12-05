package com.example.colmado.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.colmado.sync.ShopHostService

@Composable
actual fun rememberShopHost(): ShopHostController? {
    val context = LocalContext.current
    var pendingHotspot by remember { mutableStateOf(true) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val missing = requiredPermissions(pendingHotspot).filter { results[it] != true && !granted(context, it) }
        if (missing.isEmpty()) startChecked(context, pendingHotspot)
        else ShopHostService.state.value = ShopHostState(
            ShopHostStatus.Failed("Sin el permiso de ${if (Build.VERSION.SDK_INT >= 33) "dispositivos Wi-Fi cercanos" else "ubicación"} no se puede crear el punto de acceso.")
        )
    }
    return remember {
        object : ShopHostController {
            override val state: State<ShopHostState> = ShopHostService.state

            override fun open(hotspot: Boolean) {
                pendingHotspot = hotspot
                // La notificación es opcional: se pide junto a las demás, pero no bloquea
                val ask = (requiredPermissions(hotspot) + optionalPermissions()).filter { !granted(context, it) }
                if (ask.isEmpty()) startChecked(context, hotspot) else launcher.launch(ask.toTypedArray())
            }

            override fun close() = ShopHostService.close(context)
        }
    }
}

private fun startChecked(context: Context, hotspot: Boolean) {
    // Android 8 a 12 exige la ubicación encendida para crear el punto de acceso
    if (hotspot && Build.VERSION.SDK_INT in 26..32) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!LocationManagerCompat.isLocationEnabled(lm)) {
            ShopHostService.state.value = ShopHostState(ShopHostStatus.Failed("Activa la ubicación (GPS) del móvil para crear el punto de acceso."))
            return
        }
    }
    ShopHostService.open(context, hotspot)
}

private fun requiredPermissions(hotspot: Boolean): List<String> = when {
    !hotspot -> emptyList()
    Build.VERSION.SDK_INT >= 33 -> listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
    Build.VERSION.SDK_INT >= 26 -> listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    else -> emptyList()
}

private fun optionalPermissions(): List<String> =
    if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
