package com.example.colmado.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.theme.ColmadoColors

/** Una entrada del menú lateral. [key] identifica la pantalla para marcarla como activa. */
data class DesktopNavItem(val key: String, val label: String, val onClick: () -> Unit)

/** Un grupo del menú lateral (Área de Venta, Almacén, Administración). */
data class DesktopNavSection(val title: String, val accent: Color, val items: List<DesktopNavItem>)

/** Estado de la tienda (sincronización) que se muestra arriba. */
data class DesktopShopStatus(val open: Boolean, val text: String, val onClick: () -> Unit)

/**
 * Marco de la aplicación de escritorio: menú lateral fijo con todas las secciones, barra
 * superior con la pantalla actual, el área de venta, el estado de la tienda y la fecha, y el
 * contenido en el resto de la ventana.
 */
@Composable
fun DesktopShell(
    business: String?,
    title: String,
    activeKey: String?,
    sections: List<DesktopNavSection>,
    userName: String,
    userRole: String,
    area: String?,
    today: String,
    shop: DesktopShopStatus?,
    onHome: () -> Unit,
    onAccount: () -> Unit,
    onAbout: () -> Unit,
    onLogout: () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        // ---------------------------------------------------------------- Menú lateral
        Column(Modifier.width(250.dp).fillMaxHeight().background(ColmadoColors.Navy)) {
            Column(
                Modifier.fillMaxWidth().clickable(onClick = onHome).padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text("Colmado", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                Box(Modifier.padding(top = 2.dp).width(70.dp).height(3.dp).clip(RoundedCornerShape(50)).background(ColmadoColors.Orange))
                business?.let {
                    Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
                NavRow("Inicio", activeKey == "inicio", ColmadoColors.Orange, onHome)
                sections.forEach { section ->
                    Row(Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(section.accent))
                        Text(
                            section.title.uppercase(), color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    section.items.forEach { item -> NavRow(item.label, item.key == activeKey, section.accent, item.onClick) }
                }
            }
            // Usuario y salida
            Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.18f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onAccount)) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(ColmadoColors.Orange), contentAlignment = Alignment.Center) {
                        Text(userName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(userName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$userRole · Mi cuenta", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                    }
                }
                Row {
                    Text("Acerca de", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.clickable(onClick = onAbout).padding(vertical = 4.dp))
                    Spacer(Modifier.weight(1f))
                    Text("Cerrar sesión", color = ColmadoColors.Orange, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onLogout).padding(vertical = 4.dp))
                }
            }
        }
        // ---------------------------------------------------------------- Barra superior + contenido
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().height(58.dp).background(Color.White).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = ColmadoColors.NavyText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                area?.let { Chip(it, ColmadoColors.Blue) }
                shop?.let { s ->
                    Spacer(Modifier.width(10.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background((if (s.open) Color(0xFF1FA34A) else Color(0xFF6B7A99)).copy(alpha = 0.12f))
                            .clickable(onClick = s.onClick).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (s.open) Color(0xFF1FA34A) else Color(0xFF9AA6BF)))
                        Text(s.text, color = ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(today, color = Color(0xFF6B7A99), fontSize = 13.sp)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE3EAF5)))
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun NavRow(label: String, active: Boolean, accent: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp).clip(RoundedCornerShape(10.dp))
            .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(18.dp).clip(RoundedCornerShape(50)).background(if (active) accent else Color.Transparent))
        Text(
            label, color = if (active) Color.White else Color.White.copy(alpha = 0.82f), fontSize = 14.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(start = 10.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Chip(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.1f)).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
