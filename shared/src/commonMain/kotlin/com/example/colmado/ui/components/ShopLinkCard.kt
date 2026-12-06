package com.example.colmado.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.platform.ShopGuestController
import com.example.colmado.platform.ShopGuestStatus
import com.example.colmado.platform.formatDateTime
import com.example.colmado.ui.theme.ColmadoColors

/**
 * Enlace del móvil de venta con la tienda abierta en el móvil de la dueña: estado y botón para
 * escanear el código. La sincronización es del móvil, no de una persona: no hace falta entrar
 * con ninguna cuenta (y menos con la del administrador).
 */
@Composable
fun ShopLinkCard(guest: ShopGuestController, modifier: Modifier = Modifier, background: Color = Color.White) {
    val status = guest.state.value.status
    val (text, color) = when (status) {
        is ShopGuestStatus.Connected -> (if (status.peers.isNotEmpty()) "Sincronizado con " + status.peers.joinToString(", ") + " · " else "Al día · ") + formatDateTime(status.lastSync).substringAfter(' ') to Color(0xFF1FA34A)
        is ShopGuestStatus.Joined -> "Datos importados" to Color(0xFF1FA34A)
        is ShopGuestStatus.Working -> status.step to Color(0xFF6B7A99)
        is ShopGuestStatus.Reconnecting -> status.message to Color(0xFFE08A00)
        is ShopGuestStatus.Failed -> status.message to Color(0xFFD93025)
        ShopGuestStatus.Idle -> "Sin enlazar. Pide a la dueña que abra la tienda y escanea su código." to Color(0xFF6B7A99)
    }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(background).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Text("Enlace con la tienda", color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
        }
        Text(text, color = color, fontSize = 13.sp)
        if (status !is ShopGuestStatus.Connected && status !is ShopGuestStatus.Working) {
            Text(
                "Escanear código de la tienda",
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(ColmadoColors.Blue)
                    .clickable { guest.scanAndConnect() }.padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}
