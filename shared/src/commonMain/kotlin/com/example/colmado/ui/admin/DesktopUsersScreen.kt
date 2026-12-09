package com.example.colmado.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.UserException
import com.example.colmado.data.UserService
import com.example.colmado.db.App_user
import com.example.colmado.db.Location
import com.example.colmado.platform.formatDateTime
import com.example.colmado.session.Session
import com.example.colmado.ui.desktop.DIcon
import com.example.colmado.ui.desktop.DesktopIcon
import com.example.colmado.ui.desktop.IconBadge
import com.example.colmado.ui.theme.ColmadoColors

private val Line = Color(0xFFE3EAF5)
private const val PAGE = 10

private enum class UserFilter(val label: String) { Todos("Todos"), Activos("Activos"), Inactivos("Inactivos"), Admin("Administrador"), Vendedores("Vendedores"), Elaboradores("Elaboradores") }

/** Fila de la tabla: el usuario con sus datos ya calculados. */
private data class UserRowData(val user: App_user, val isAdmin: Boolean, val active: Boolean, val areas: String, val permissions: Int, val lastLogin: Long?) {
    val isProducer: Boolean get() = user.role == "PRODUCER"
}

/**
 * Usuarios en el PC: indicadores, buscador, filtros y la tabla como protagonista. Los permisos y
 * las áreas de cada vendedor se editan en su ficha («Editar»).
 */
@Composable
internal fun DesktopUsersList(
    session: Session,
    users: UserService,
    salesAreas: List<Location>,
    productionAreas: List<Location>,
    producersEnabled: Boolean,
    version: Int,
    onOpen: (String) -> Unit,
    onChanged: () -> Unit,
    onOpenOwnAccount: () -> Unit,
) {
    val areaNames = remember(salesAreas, productionAreas) { (salesAreas + productionAreas).associate { it.id to it.name } }
    val rows = remember(version) {
        users.admins().map { UserRowData(it, true, true, "Todas", SellerPermission.entries.size, users.lastLogin(it.id)) } +
            users.sellers().map { s ->
                val ids = users.locationIdsOf(s.id)
                UserRowData(
                    s, false, s.active == 1L,
                    ids.mapNotNull { areaNames[it] }.sorted().joinToString(", ").ifEmpty { "Sin área" },
                    users.permissionNamesOf(s.id).size, users.lastLogin(s.id),
                )
            }
    }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(UserFilter.Todos) }
    var page by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val shown = rows.filter { r ->
        (query.isBlank() || r.user.name.contains(query.trim(), ignoreCase = true) || r.areas.contains(query.trim(), ignoreCase = true)) &&
            when (filter) {
                UserFilter.Todos -> true
                UserFilter.Activos -> r.active
                UserFilter.Inactivos -> !r.active
                UserFilter.Admin -> r.isAdmin
                UserFilter.Vendedores -> !r.isAdmin && !r.isProducer
                UserFilter.Elaboradores -> r.isProducer
            }
    }
    val pages = ((shown.size + PAGE - 1) / PAGE).coerceAtLeast(1)
    if (page >= pages) page = pages - 1
    val pageRows = shown.drop(page * PAGE).take(PAGE)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // ---------------------------------------------------------------- Encabezado
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Usuarios", color = ColmadoColors.NavyText, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Text("Administra los usuarios y sus accesos a Colmado", color = Muted, fontSize = 14.sp)
            }
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Orange).clickable { creating = true }.padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopIcon(DIcon.Plus, Color.White, Modifier.size(18.dp))
                Text("Nuevo usuario", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
            }
        }
        notice?.let { Notice(it.first, it.second) }
        // ---------------------------------------------------------------- Indicadores
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Stat(DIcon.Users, ColmadoColors.Blue, "Total usuarios", rows.size.toString(), Modifier.weight(1f))
            Stat(DIcon.User, Success, "Activos", rows.count { it.active }.toString(), Modifier.weight(1f))
            Stat(DIcon.User, Muted, "Inactivos", rows.count { !it.active }.toString(), Modifier.weight(1f))
        }
        // ---------------------------------------------------------------- Tabla
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(18.dp))) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.widthIn(min = 280.dp).weight(1f).clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DesktopIcon(DIcon.Search, Muted, Modifier.size(18.dp))
                    Box(Modifier.weight(1f).padding(start = 8.dp)) {
                        if (query.isEmpty()) Text("Buscar por nombre o área…", color = Muted, fontSize = 14.sp)
                        BasicTextField(query, { query = it.take(40); page = 0 }, singleLine = true, textStyle = TextStyle(color = ColmadoColors.NavyText, fontSize = 14.sp), modifier = Modifier.fillMaxWidth())
                    }
                }
                UserFilter.entries.filter { it != UserFilter.Elaboradores || producersEnabled || rows.any { r -> r.isProducer } }.forEach { f ->
                    val on = f == filter
                    Text(
                        f.label, color = if (on) Color.White else ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) ColmadoColors.Blue else ColmadoColors.Background)
                            .clickable { filter = f; page = 0 }.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            // Cabecera de columnas
            Row(Modifier.fillMaxWidth().background(ColmadoColors.Background).padding(horizontal = 20.dp, vertical = 10.dp)) {
                Head("Usuario", 2.4f); Head("Rol", 1.1f); Head("Área asignada", 1.6f); Head("Estado", 0.9f); Head("Último acceso", 1.3f); Head("Acciones", 1.2f)
            }
            if (pageRows.isEmpty()) Text("No hay usuarios que coincidan.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
            pageRows.forEach { r ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(2.4f), verticalAlignment = Alignment.CenterVertically) {
                        val initials = r.user.name.trim().split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(if (r.isAdmin) ColmadoColors.Orange else if (!r.active) Color(0xFFB0B8C4) else if (r.isProducer) com.example.colmado.ui.elaboracion.ElabGreen else ColmadoColors.Blue),
                            contentAlignment = Alignment.Center,
                        ) { Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(r.user.name, color = ColmadoColors.NavyText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (r.isAdmin) "Acceso a todo · entra con PIN" else if (r.isProducer) "Elaboración · entra con PIN" else "${r.permissions} permisos · entra con PIN", color = Muted, fontSize = 12.sp)
                        }
                    }
                    Box(Modifier.weight(1.1f)) { Badge(com.example.colmado.data.roleLabel(r.user.role), if (r.isAdmin) ColmadoColors.Orange else if (r.isProducer) com.example.colmado.ui.elaboracion.ElabGreen else ColmadoColors.Blue) }
                    Text(r.areas, color = ColmadoColors.NavyText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.6f).padding(end = 8.dp))
                    Box(Modifier.weight(0.9f)) { Badge(if (r.active) "Activo" else "Inactivo", if (r.active) Success else Muted) }
                    Text(r.lastLogin?.let { formatDateTime(it) } ?: "Nunca", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1.3f))
                    Row(Modifier.weight(1.2f), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (r.isAdmin) onOpenOwnAccount() else onOpen(r.user.id) }.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DesktopIcon(DIcon.Pencil, ColmadoColors.Blue, Modifier.size(15.dp))
                            Text("Editar", color = ColmadoColors.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
                        }
                        if (!r.isAdmin) MoreMenu(r, onPermissions = { onOpen(r.user.id) }) { active ->
                            users.setActive(r.user.id, active, session.user.id)
                            notice = "${r.user.name}: ${if (active) "reactivado" else "desactivado"}" to false
                            onChanged()
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Mostrando ${pageRows.size} de ${shown.size} ${if (shown.size == 1) "usuario" else "usuarios"}", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                PageButton(DIcon.ChevronLeft, page > 0) { page-- }
                Text("${page + 1} / $pages", color = ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp))
                PageButton(DIcon.ChevronRight, page < pages - 1) { page++ }
            }
        }
        Text(
            "Colmado tiene un único administrador, con acceso a todo. Los vendedores trabajan en el Área de Venta con los permisos que les des en su ficha" +
                if (producersEnabled) "; los elaboradores, en su área de elaboración, sin ver costos." else ".",
            color = Muted, fontSize = 12.sp,
        )
    }

    if (creating) NewUserDialog(salesAreas, productionAreas, producersEnabled, onDismiss = { creating = false }) { name, pin, areaIds, active, producer ->
        try {
            val id = if (producer) users.createProducer(name, pin, areaIds) else users.createSeller(name, pin, setOf(SellerPermission.SUSPEND_SALE), areaIds)
            if (!active) users.setActive(id, false, session.user.id)
            users.audit(session.user.id, if (producer) "PRODUCER_CREATED" else "SELLER_CREATED", name)
            creating = false
            notice = "Usuario «${name.trim()}» creado" to false
            onChanged()
            null
        } catch (e: UserException) {
            e.message
        }
    }
}

@Composable
private fun NewUserDialog(allSalesAreas: List<Location>, productionAreas: List<Location>, producersEnabled: Boolean, onDismiss: () -> Unit, onSave: (String, String, Set<String>, Boolean, Boolean) -> String?) {
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var producer by remember { mutableStateOf(false) }
    // Vendedor: áreas de venta; elaborador: áreas de elaboración
    val salesAreas = if (producer) productionAreas else allSalesAreas
    var areas by remember(producer) { mutableStateOf(if (salesAreas.size == 1) setOf(salesAreas.single().id) else emptySet()) }
    var active by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(560.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(DIcon.User, ColmadoColors.Blue, 40.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Nuevo usuario", color = ColmadoColors.NavyText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (!producersEnabled) "Un vendedor que entra con su nombre y su PIN" else "Un vendedor o un elaborador que entra con su nombre y su PIN", color = Muted, fontSize = 13.sp)
                }
            }
            Field("Nombre completo", name, { name = it.take(40); error = null }, capitalize = true)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("PIN (4 a 6 cifras)", pin, { pin = it.filter(Char::isDigit).take(6); error = null }, Modifier.weight(1f), keyboard = KeyboardType.NumberPassword, secret = true)
                Field("Repite el PIN", confirm, { confirm = it.filter(Char::isDigit).take(6); error = null }, Modifier.weight(1f), keyboard = KeyboardType.NumberPassword, secret = true)
            }
            Text("Configuración de acceso", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rol", color = Muted, fontSize = 14.sp, modifier = Modifier.width(110.dp))
                if (!producersEnabled) {
                    Badge("Vendedor", ColmadoColors.Blue)
                } else {
                    com.example.colmado.ui.almacen.Choice("Vendedor", !producer, ColmadoColors.Blue) { producer = false; error = null }
                    Spacer(Modifier.width(8.dp))
                    com.example.colmado.ui.almacen.Choice("Elaborador", producer, com.example.colmado.ui.elaboracion.ElabGreen) { producer = true; error = null }
                }
                Text(if (producer) "  · Elaboración, sin ver costos" else "  · Área de Venta con permisos a elegir", color = Muted, fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.Top) {
                Text("Áreas de trabajo", color = Muted, fontSize = 14.sp, modifier = Modifier.width(110.dp).padding(top = 12.dp))
                Column(Modifier.weight(1f)) {
                    if (salesAreas.isEmpty()) Text(if (producer) "No hay áreas de elaboración. Créalas en «Áreas y almacenes»." else "No hay áreas de venta. Créalas en «Áreas y almacenes».", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
                    salesAreas.forEach { a ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { areas = if (a.id in areas) areas - a.id else areas + a.id },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(a.id in areas, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = ColmadoColors.Blue))
                            Text(a.name, color = ColmadoColors.NavyText, fontSize = 14.sp)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Usuario activo", color = Muted, fontSize = 14.sp, modifier = Modifier.width(110.dp))
                Switch(active, { active = it }, colors = SwitchDefaults.colors(checkedTrackColor = Success))
                Text(if (active) "  Sí, puede entrar" else "  No (se activa después)", color = ColmadoColors.NavyText, fontSize = 13.sp)
            }
            Notice(error, isError = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                Spacer(Modifier.weight(1f))
                ActionButton("Cancelar", Modifier.width(140.dp), color = Muted, onClick = onDismiss)
                ActionButton("Guardar usuario", Modifier.width(190.dp), enabled = name.isNotBlank() && pin.length >= 4) {
                    error = when {
                        pin != confirm -> "Los PIN no coinciden"
                        areas.isEmpty() && salesAreas.isNotEmpty() -> "Elige al menos un área de trabajo"
                        else -> onSave(name, pin, areas, active, producer)
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreMenu(r: UserRowData, onPermissions: () -> Unit, onSetActive: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable { open = true }, contentAlignment = Alignment.Center) {
            DesktopIcon(DIcon.More, Muted, Modifier.size(18.dp))
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Color.White) {
            DropdownMenuItem(
                text = { Text("Permisos, áreas y PIN", color = ColmadoColors.NavyText) },
                leadingIcon = { DesktopIcon(DIcon.Key, ColmadoColors.Blue, Modifier.size(16.dp)) },
                onClick = { open = false; onPermissions() },
            )
            DropdownMenuItem(
                text = { Text(if (r.active) "Desactivar" else "Reactivar", color = if (r.active) Danger else Success) },
                leadingIcon = { DesktopIcon(DIcon.User, if (r.active) Danger else Success, Modifier.size(16.dp)) },
                onClick = { open = false; onSetActive(!r.active) },
            )
        }
    }
}

@Composable
private fun Stat(icon: DIcon, color: Color, title: String, value: String, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, color, 44.dp)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, color = Muted, fontSize = 13.sp)
            Text(value, color = ColmadoColors.NavyText, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Head(text: String, weight: Float) =
    Text(text.uppercase(), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, modifier = Modifier.weight(weight))

@Composable
private fun Badge(text: String, color: Color) = Text(
    text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp),
)

@Composable
private fun PageButton(icon: DIcon, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Line, RoundedCornerShape(8.dp)).then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { DesktopIcon(icon, if (enabled) ColmadoColors.NavyText else Line, Modifier.size(16.dp)) }
}
