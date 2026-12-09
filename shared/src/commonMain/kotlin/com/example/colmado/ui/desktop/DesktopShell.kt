package com.example.colmado.ui.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.db.Location
import com.example.colmado.ui.theme.ColmadoColors

/** Una entrada del menú lateral. [key] identifica la pantalla; [highlight]: icono en naranja (lo más usado). */
data class DesktopNavItem(val key: String, val label: String, val icon: DIcon, val highlight: Boolean = false, val onClick: () -> Unit)

/** Un grupo del menú lateral (Área de Venta, Almacén, Administración). */
data class DesktopNavSection(val title: String, val items: List<DesktopNavItem>)

/** Estado de la tienda (sincronización) que se muestra arriba. */
data class DesktopShopStatus(val open: Boolean, val text: String, val onClick: () -> Unit)

/** Un aviso del centro de notificaciones (campana de la barra superior). */
data class DesktopNotice(val icon: DIcon, val color: Color, val title: String, val detail: String, val onClick: () -> Unit)

private val NavyLight = Color(0xFF2B4B86)
private val SectionBlue = Color(0xFF8FB4FF)
private val Line = Color.White.copy(alpha = 0.14f)
internal val SoftText = Color(0xFF6B7A99)
internal val Border = Color(0xFFE3EAF5)

/**
 * Marco de la aplicación de escritorio: menú lateral fijo (plegable) con todas las secciones,
 * barra superior con la pantalla, el área de venta, la tienda, los avisos y la fecha, y el
 * contenido en el resto de la ventana.
 */
@Composable
fun DesktopShell(
    title: String,
    activeKey: String?,
    sections: List<DesktopNavSection>,
    userName: String,
    userRole: String,
    area: Location?,
    areas: List<Location>,
    onChangeArea: ((Location) -> Unit)?,
    shop: DesktopShopStatus?,
    notices: List<DesktopNotice>,
    onHome: () -> Unit,
    onAccount: () -> Unit,
    onAbout: () -> Unit,
    onLogout: () -> Unit,
    content: @Composable () -> Unit,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    // Módulos recogidos en el menú (se pliegan tocando su título)
    var folded by rememberSaveable { mutableStateOf(listOf<String>()) }
    val width by animateDpAsState(if (collapsed) 76.dp else 256.dp)
    Row(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        // ---------------------------------------------------------------- Menú lateral
        Column(Modifier.width(width).fillMaxHeight().background(ColmadoColors.Navy)) {
            // Marca y botón para plegar el menú
            Row(Modifier.fillMaxWidth().padding(start = if (collapsed) 0.dp else 20.dp, top = 18.dp, end = if (collapsed) 0.dp else 10.dp), verticalAlignment = Alignment.Top,
                horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start) {
                if (!collapsed) {
                    Column(Modifier.weight(1f).clickable(onClick = onHome)) {
                        Text("Colmado", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                        Box(Modifier.padding(top = 2.dp).width(64.dp).height(3.dp).clip(RoundedCornerShape(50)).background(ColmadoColors.Orange))
                        Text("KHRONOS DeV", color = SectionBlue, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                IconButton(if (collapsed) DIcon.ExpandRight else DIcon.CollapseLeft, Color.White.copy(alpha = 0.7f), if (collapsed) "Mostrar el menú" else "Plegar el menú") { collapsed = !collapsed }
            }
            Box(Modifier.padding(horizontal = 12.dp, vertical = 16.dp).fillMaxWidth().height(1.dp).background(Line))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
                NavRow(DesktopNavItem("inicio", "Inicio", DIcon.Dashboard, onClick = onHome), activeKey == "inicio", collapsed)
                sections.forEach { section ->
                    val isFolded = !collapsed && section.title in folded
                    if (collapsed) {
                        Box(Modifier.padding(horizontal = 22.dp, vertical = 10.dp).fillMaxWidth().height(1.dp).background(Line))
                    } else {
                        Row(
                            Modifier.padding(start = 12.dp, end = 10.dp, top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .clickable { folded = if (isFolded) folded - section.title else folded + section.title }
                                .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(SectionBlue))
                            Text(
                                section.title.uppercase(), color = SectionBlue, fontSize = 11.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 6.dp).weight(1f),
                            )
                            if (isFolded) Text("${section.items.size}", color = SectionBlue.copy(alpha = 0.8f), fontSize = 11.sp, modifier = Modifier.padding(end = 6.dp))
                            DesktopIcon(
                                if (isFolded) DIcon.ChevronRight else DIcon.ChevronDown, SectionBlue,
                                Modifier.size(14.dp),
                            )
                        }
                    }
                    // Recogido: solo queda a la vista la pantalla abierta (si es de este módulo)
                    androidx.compose.animation.AnimatedVisibility(!isFolded) {
                        Column { section.items.forEach { item -> NavRow(item, item.key == activeKey, collapsed) } }
                    }
                    if (isFolded) section.items.firstOrNull { it.key == activeKey }?.let { NavRow(it, true, collapsed) }
                }
            }
            Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(1.dp).background(Line))
            UserMenu(userName, userRole, collapsed, onAccount, onAbout, onLogout)
        }
        // ---------------------------------------------------------------- Barra superior + contenido
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().height(60.dp).background(Color.White).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(title, color = ColmadoColors.NavyText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (area != null) AreaSelector(area, areas, onChangeArea)
                shop?.let { s ->
                    Pill(
                        dot = if (s.open) Color(0xFF1FA34A) else Color(0xFF9AA6BF),
                        text = s.text,
                        background = if (s.open) Color(0xFFE6F6EC) else Color(0xFFF0F3F8),
                        onClick = s.onClick,
                    )
                }
                Notifications(notices)
                Text(longToday(), color = SoftText, fontSize = 13.sp, maxLines = 1)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Border))
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun NavRow(item: DesktopNavItem, active: Boolean, collapsed: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.dp).clip(RoundedCornerShape(10.dp))
            .background(if (active) NavyLight else Color.Transparent)
            .clickable(onClick = item.onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
    ) {
        // Línea naranja de la sección activa
        if (!collapsed) Box(Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(50)).background(if (active) ColmadoColors.Orange else Color.Transparent))
        val tint = when {
            item.highlight -> ColmadoColors.Orange
            active -> Color.White
            else -> Color.White.copy(alpha = 0.78f)
        }
        DesktopIcon(item.icon, tint, Modifier.padding(start = if (collapsed) 0.dp else 9.dp).size(if (collapsed) 22.dp else 19.dp))
        if (!collapsed) Text(
            item.label, color = if (active) Color.White else Color.White.copy(alpha = 0.9f), fontSize = 15.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(start = 12.dp, end = 8.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Perfil desplegable: Mi cuenta, Acerca de y Cerrar sesión. */
@Composable
private fun UserMenu(userName: String, userRole: String, collapsed: Boolean, onAccount: () -> Unit, onAbout: () -> Unit, onLogout: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = if (collapsed) 0.dp else 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
        ) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(ColmadoColors.Orange), contentAlignment = Alignment.Center) {
                Text(userName.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (!collapsed) {
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(userName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(userRole, color = SectionBlue, fontSize = 12.sp)
                }
                DesktopIcon(DIcon.ChevronDown, Color.White.copy(alpha = 0.7f), Modifier.size(18.dp))
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Color.White) {
            MenuEntry(DIcon.User, "Mi cuenta") { open = false; onAccount() }
            MenuEntry(DIcon.Info, "Acerca de Colmado") { open = false; onAbout() }
            MenuEntry(DIcon.LogOut, "Cerrar sesión", Color(0xFFD93025)) { open = false; onLogout() }
        }
    }
}

@Composable
private fun MenuEntry(icon: DIcon, text: String, color: Color = ColmadoColors.NavyText, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
        leadingIcon = { DesktopIcon(icon, color, Modifier.size(18.dp)) },
        onClick = onClick,
    )
}

/** Área de venta actual; con varias, se puede cambiar aquí mismo. */
@Composable
private fun AreaSelector(area: Location, areas: List<Location>, onChange: ((Location) -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    val canChange = onChange != null && areas.size > 1
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFEAF0FB))
                .then(if (canChange) Modifier.clickable { open = true } else Modifier)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DesktopIcon(DIcon.Store, ColmadoColors.Blue, Modifier.size(16.dp))
            Text(area.name, color = ColmadoColors.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
            if (canChange) DesktopIcon(DIcon.ChevronDown, ColmadoColors.Blue, Modifier.padding(start = 4.dp).size(14.dp))
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Color.White) {
            areas.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.name, color = ColmadoColors.NavyText, fontWeight = if (a.id == area.id) FontWeight.Bold else FontWeight.Normal) },
                    leadingIcon = { DesktopIcon(DIcon.Store, if (a.id == area.id) ColmadoColors.Orange else SoftText, Modifier.size(16.dp)) },
                    onClick = { open = false; if (a.id != area.id) onChange?.invoke(a) },
                )
            }
        }
    }
}

/** Campana con el número de avisos y su lista desplegable. */
@Composable
private fun Notifications(notices: List<DesktopNotice>) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(38.dp).clip(CircleShape).clickable { open = true }, contentAlignment = Alignment.Center) {
            DesktopIcon(DIcon.Bell, ColmadoColors.NavyText, Modifier.size(20.dp))
            if (notices.isNotEmpty()) Box(
                Modifier.align(Alignment.TopEnd).offset(x = (-2).dp, y = 3.dp).size(17.dp).clip(CircleShape).background(ColmadoColors.Orange)
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(if (notices.size > 9) "9+" else notices.size.toString(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Color.White, modifier = Modifier.widthIn(min = 300.dp, max = 360.dp)) {
            Text("Avisos", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (notices.isEmpty()) Text("Todo en orden: no hay avisos.", color = SoftText, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            notices.take(8).forEach { n ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(n.title, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(n.detail, color = SoftText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    leadingIcon = { IconBadge(n.icon, n.color, 32.dp) },
                    onClick = { open = false; n.onClick() },
                )
            }
            if (notices.size > 8) Text("y ${notices.size - 8} más…", color = SoftText, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun Pill(dot: Color, text: String, background: Color, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(background).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Text(text, color = ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp), maxLines = 1)
    }
}

@Composable
private fun IconButton(icon: DIcon, tint: Color, @Suppress("UNUSED_PARAMETER") label: String, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        DesktopIcon(icon, tint, Modifier.size(18.dp))
    }
}

/** Icono dentro de un círculo suave de su color (indicadores, avisos, actividad). */
@Composable
fun IconBadge(icon: DIcon, color: Color, size: androidx.compose.ui.unit.Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 3.2f)).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        DesktopIcon(icon, color, Modifier.size(size * 0.52f))
    }
}

private val Days = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
private val Months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

/** «Lunes, 7 de diciembre de 2026». */
fun longToday(): String {
    val iso = com.example.colmado.platform.todayIso() // aaaa-mm-dd
    val (y, m, d) = iso.split('-').map { it.toInt() }
    val epochDay = com.example.colmado.data.IsoDates.epochDay(iso) ?: return iso
    val weekday = Days[((epochDay + 3) % 7).toInt().let { if (it < 0) it + 7 else it }] // 1970-01-01 fue jueves
    return "$weekday, $d de ${Months[m - 1]} de $y"
}
