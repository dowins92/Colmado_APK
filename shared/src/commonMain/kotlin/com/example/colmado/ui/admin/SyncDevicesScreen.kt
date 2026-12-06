package com.example.colmado.ui.admin

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.SyncEngine
import com.example.colmado.platform.ShopHostController
import com.example.colmado.platform.ShopHostStatus
import com.example.colmado.platform.formatDateTime
import com.example.colmado.ui.theme.ColmadoColors
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import kotlinx.coroutines.delay

/**
 * Administración → Sincronizar móviles (móvil de la dueña): abre la tienda, muestra el QR para
 * las vendedoras y el estado de cada móvil del negocio.
 */
@Composable
fun SyncDevicesScreen(
    engine: SyncEngine,
    host: ShopHostController?,
    guest: com.example.colmado.platform.ShopGuestController? = null,
    /** Móvil que hoy es el centro y quiere pasar a enlazarse con la tienda abierta en el PC. */
    linkToShop: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    // Refresco periódico de la lista de móviles y sus últimos intercambios
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(3_000); tick++ } }
    val devices = remember(tick) { engine.devices() }
    val peers = remember(tick) { engine.peers().associateBy { it.device_code } }
    val conflicts = remember(tick) { engine.openConflicts().size }

    AdminScaffold("Sincronizar móviles", onBack) {
        // Enlace con otros equipos del negocio (PC u otro móvil): se ve encima, pero la dueña siempre puede abrir su tienda
        if (guest != null) com.example.colmado.ui.components.ShopLinkCard(guest)
        if (host == null) {
            if (guest == null) AdminCard {
                SectionTitle("Solo en Android", "La tienda abierta (punto de acceso y QR) solo funciona en el móvil Android de la dueña.")
            }
        } else {
            ShopCard(host)
            if (linkToShop != null && host.state.value.status == com.example.colmado.platform.ShopHostStatus.Closed) AdminCard {
                SectionTitle("¿La tienda está en un PC?", "Si el centro del negocio es el PC de la tienda, enlaza este móvil con él: abre la tienda en el PC y escanea su código con este móvil (conectado a la misma Wi-Fi).")
                ActionButton("Enlazar con la tienda del PC", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) { linkToShop() }
            }
        }

        AdminCard {
            SectionTitle("Móviles del negocio", "Cada uno numera sus comprobantes con su número (VEN-02-0001)")
            if (devices.isEmpty()) Text("Aún no hay móviles enlazados.", color = Muted, fontSize = 14.sp)
            devices.forEach { d ->
                val state = host?.state?.value
                val contact = state?.contacts?.get(d.code) ?: peers[d.code]?.last_sync_at
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(if (d.code == engine.selfCode()) ColmadoColors.Orange else ColmadoColors.Blue), contentAlignment = Alignment.Center) {
                        Text(d.number.toString().padStart(2, '0'), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(d.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                d.code == engine.selfCode() -> "Este móvil (principal)"
                                contact != null -> "Último intercambio: ${formatDateTime(contact)}"
                                else -> "Sin intercambios todavía"
                            },
                            color = Muted, fontSize = 12.sp,
                        )
                    }
                }
            }
            if (conflicts > 0) {
                Notice("$conflicts cambios recibidos no se pudieron aplicar (p. ej. un código de barras repetido).", true)
            }
        }
    }
}

@Composable
private fun ShopCard(host: ShopHostController) {
    val state = host.state.value
    AdminCard {
        when (val status = state.status) {
            ShopHostStatus.Closed -> {
                if (host.supportsHotspot) {
                    SectionTitle(
                        "Tienda cerrada",
                        "Al abrir la tienda, este móvil crea un Wi-Fi propio y muestra un QR. La vendedora lo escanea una vez y sus ventas y tus salidas se mantienen al día solas durante la jornada.",
                    )
                    ActionButton("Abrir tienda", Modifier.fillMaxWidth()) { host.open(hotspot = true) }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextLink("Usar la Wi-Fi del local en su lugar") { host.open(hotspot = false) }
                    }
                } else {
                    // PC de la tienda: es el centro del negocio y usa la red del local
                    SectionTitle(
                        "Tienda cerrada",
                        "Este PC es el centro del negocio. Al abrir la tienda muestra un QR: los móviles (la dueña y las vendedoras) lo escanean conectados a la misma Wi-Fi del local y se mantienen al día solos.",
                    )
                    ActionButton("Abrir tienda", Modifier.fillMaxWidth()) { host.open(hotspot = false) }
                    Text("Si Windows pregunta por el firewall, permite el acceso en redes privadas.", color = Muted, fontSize = 12.sp)
                }
            }
            ShopHostStatus.Starting -> {
                SectionTitle("Abriendo la tienda…", if (host.supportsHotspot) "Creando el punto de acceso Wi-Fi" else "Preparando la conexión en la red del local")
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ColmadoColors.Orange)
                }
            }
            is ShopHostStatus.Open -> {
                SectionTitle("Tienda abierta", if (host.supportsHotspot) "En el móvil de la vendedora: Importar datos → Escanear código" else "En cada móvil: Importar datos (móvil nuevo) o «Enlazar con la tienda del PC» → Escanear código")
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        rememberQrCodePainter(status.invite.toQr()),
                        contentDescription = "Código QR para enlazar el móvil de la vendedora",
                        modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).padding(12.dp),
                    )
                }
                Text(
                    if (status.hotspot) "Wi-Fi: ${status.invite.ssid}" else "Usando la Wi-Fi del local · ${status.invite.addresses.firstOrNull() ?: ""}",
                    color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                if (status.hotspot) {
                    Text(
                        "Mientras la tienda esté abierta, conviene que este móvil esté cargando. Algunos móviles cortan los datos móviles con el punto de acceso activo.",
                        color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.log.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Actividad", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        state.log.take(6).forEach { Text(it, color = Muted, fontSize = 13.sp) }
                    }
                }
                ActionButton("Cerrar tienda", Modifier.fillMaxWidth(), color = Danger) { host.close() }
            }
            is ShopHostStatus.Failed -> {
                SectionTitle("No se pudo abrir la tienda")
                Notice(status.message, true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Reintentar", Modifier.weight(1f)) { host.open(hotspot = true) }
                    ActionButton("Wi-Fi del local", Modifier.weight(1f), color = ColmadoColors.Blue) { host.open(hotspot = false) }
                }
            }
        }
    }
}
