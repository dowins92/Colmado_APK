package com.example.colmado.ui.admin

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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.UserException
import com.example.colmado.data.UserService
import com.example.colmado.db.App_user
import com.example.colmado.db.Location
import com.example.colmado.session.Session
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.theme.ColmadoColors

/** Gestión de usuarios: un único administrador y los vendedores con sus permisos y áreas. */
@Composable
fun UsersAdminScreen(
    session: Session,
    users: UserService,
    salesAreas: List<Location>,
    onBack: () -> Unit,
    /** Áreas de elaboración (vacío si la licencia no incluye Elaboración): permiten crear elaboradores. */
    productionAreas: List<Location> = emptyList(),
    /** La licencia incluye Elaboración: se pueden crear elaboradores aunque aún no haya áreas de elaboración. */
    producersEnabled: Boolean = productionAreas.isNotEmpty(),
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) } // fuerza la relectura tras cada cambio
    val selected = remember(selectedId, version) { selectedId?.let { users.sellers().firstOrNull { s -> s.id == it } } }

    if (selected != null) {
        PlatformBackHandler { selectedId = null }
        SellerDetail(session, users, selected, if (selected.role == "PRODUCER") productionAreas else salesAreas, onChanged = { version++ }, onBack = { selectedId = null })
    } else if (com.example.colmado.LocalDesktopShell.current) {
        // PC: tabla de usuarios con indicadores, buscador y filtros
        val openAccount = com.example.colmado.ui.account.LocalOpenUserMenu.current
        DesktopUsersList(
            session, users, salesAreas, productionAreas, producersEnabled, version,
            onOpen = { selectedId = it }, onChanged = { version++ }, onOpenOwnAccount = { openAccount?.invoke() },
        )
    } else {
        UsersList(session, users, salesAreas, productionAreas, producersEnabled, version, onOpen = { selectedId = it }, onChanged = { version++ }, onBack = onBack)
    }
}

@Composable
private fun UsersList(
    session: Session,
    users: UserService,
    salesAreas: List<Location>,
    productionAreas: List<Location>,
    withProducers: Boolean,
    version: Int,
    onOpen: (String) -> Unit,
    onChanged: () -> Unit,
    onBack: () -> Unit,
) {
    val sellers = remember(version) { users.sellers() }
    var creating by remember { mutableStateOf(false) }
    AdminScaffold("Usuarios y permisos", onBack) {
        AdminCard {
            SectionTitle("Administrador", "Tiene acceso a todo. Su PIN y su huella se cambian desde su menú de usuario.")
            UserRow(session.user, subtitle = "Administrador", onClick = null)
        }
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionTitle(
                        if (withProducers) "Vendedores y elaboradores" else "Vendedores",
                        "${sellers.size} en total · " + if (withProducers) "Ventas o Elaboración" else "solo acceden a Ventas",
                    )
                }
                if (!creating) TextLink(if (withProducers) "+ Nuevo usuario" else "+ Nuevo vendedor") { creating = true }
            }
            if (creating) {
                NewSellerForm(
                    allowProducer = withProducers,
                    onCancel = { creating = false },
                    onCreate = { name, pin, producer ->
                        try {
                            // Por defecto: puede poner ventas en espera y trabaja en la única área (si solo hay una)
                            val id = if (producer) {
                                users.createProducer(name, pin, if (productionAreas.size == 1) setOf(productionAreas.single().id) else emptySet())
                                    .also { users.audit(session.user.id, "PRODUCER_CREATED", name) }
                            } else {
                                val areas = if (salesAreas.size == 1) setOf(salesAreas.single().id) else emptySet()
                                users.createSeller(name, pin, setOf(SellerPermission.SUSPEND_SALE), areas)
                                    .also { users.audit(session.user.id, "SELLER_CREATED", name) }
                            }
                            creating = false
                            onChanged()
                            onOpen(id)
                            null
                        } catch (e: UserException) {
                            e.message
                        }
                    },
                )
            }
            if (sellers.isEmpty() && !creating) {
                Text("Aún no hay vendedores. Crea el primero con «+ Nuevo vendedor».", color = Muted, fontSize = 14.sp)
            }
            sellers.forEach { s ->
                val perms = users.permissionNamesOf(s.id).size
                val areas = users.locationIdsOf(s.id).size
                UserRow(
                    s,
                    subtitle = (if (s.active == 1L) "" else "Desactivado · ") +
                        if (s.role == "PRODUCER") "Elaborador · $areas áreas" else "$perms permisos · $areas áreas",
                    onClick = { onOpen(s.id) },
                )
            }
        }
    }
}

@Composable
private fun UserRow(user: App_user, subtitle: String, onClick: (() -> Unit)?) {
    val active = user.active == 1L
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val initials = user.name.trim().split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(
                when {
                    user.role == "ADMIN" -> ColmadoColors.Orange
                    active && user.role == "PRODUCER" -> com.example.colmado.ui.elaboracion.ElabGreen
                    active -> ColmadoColors.Blue
                    else -> Color(0xFFB0B8C4)
                }
            ),
            contentAlignment = Alignment.Center,
        ) { Text(initials, color = Color.White, fontWeight = FontWeight.Bold) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(user.name, color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = if (active) Muted else Danger, fontSize = 12.sp)
        }
        if (onClick != null) Chevron(Modifier.size(18.dp), color = Muted)
    }
}

@Composable
private fun NewSellerForm(allowProducer: Boolean, onCancel: () -> Unit, onCreate: (String, String, Boolean) -> String?) {
    var name by remember { mutableStateOf("") }
    var producer by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (allowProducer) "Nuevo usuario" else "Nuevo vendedor", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
        if (allowProducer) com.example.colmado.ui.almacen.ChoiceRow("Rol") {
            com.example.colmado.ui.almacen.Choice("Vendedor", !producer, ColmadoColors.Blue) { producer = false }
            com.example.colmado.ui.almacen.Choice("Elaborador", producer, com.example.colmado.ui.elaboracion.ElabGreen) { producer = true }
        }
        Field("Nombre", name, { name = it.take(40); error = null }, capitalize = true)
        Field("PIN inicial (4 a 6 cifras)", pin, { pin = it.filter(Char::isDigit).take(6); error = null }, keyboard = KeyboardType.NumberPassword, secret = true)
        Field("Repite el PIN", confirm, { confirm = it.filter(Char::isDigit).take(6); error = null }, keyboard = KeyboardType.NumberPassword, secret = true)
        Notice(error, isError = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton("Cancelar", Modifier.weight(1f), color = Muted, onClick = onCancel)
            ActionButton("Crear", Modifier.weight(1f), enabled = name.isNotBlank() && pin.length >= 4) {
                error = if (pin != confirm) "Los PIN no coinciden" else onCreate(name, pin, producer)
            }
        }
    }
}

@Composable
private fun SellerDetail(
    session: Session,
    users: UserService,
    seller: App_user,
    salesAreas: List<Location>,
    onChanged: () -> Unit,
    onBack: () -> Unit,
) {
    val adminId = session.user.id
    var name by remember(seller.id) { mutableStateOf(seller.name) }
    var permissions by remember(seller.id) { mutableStateOf(users.permissionNamesOf(seller.id)) }
    var areas by remember(seller.id) { mutableStateOf(users.locationIdsOf(seller.id)) }
    var newPin by remember(seller.id) { mutableStateOf("") }
    var notice by remember(seller.id) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val active = seller.active == 1L
    val producer = seller.role == "PRODUCER"

    AdminScaffold(seller.name, onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            SectionTitle("Datos")
            Field("Nombre", name, { name = it.take(40) }, capitalize = true)
            ActionButton("Guardar nombre", Modifier.fillMaxWidth(), enabled = name.isNotBlank() && name != seller.name) {
                val error = users.rename(seller.id, name, adminId)
                notice = (error ?: "Nombre actualizado") to (error != null)
                onChanged()
            }
        }
        if (producer) AdminCard {
            SectionTitle("Elaborador", "Produce, envía lo elaborado a venta y pide materias primas al almacén. No ve costos, precios ni fichas de costo.")
        } else AdminCard {
            SectionTitle("Permisos en el Área de Venta", "Vender siempre puede; elige qué más puede hacer")
            SellerPermission.entries.forEach { p ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.label, color = ColmadoColors.NavyText, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = p in permissions,
                        onCheckedChange = { on ->
                            permissions = if (on) permissions + p else permissions - p
                            users.setPermissions(seller.id, permissions, adminId)
                            notice = "Permisos guardados" to false
                            onChanged()
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = ColmadoColors.Blue),
                    )
                }
            }
        }
        AdminCard {
            SectionTitle(if (producer) "Áreas de elaboración" else "Áreas de venta", "Dónde puede trabajar; si tiene varias, elige al iniciar sesión")
            if (salesAreas.isEmpty()) Text(if (producer) "No hay áreas de elaboración. Créalas en «Áreas y almacenes»." else "No hay áreas de venta. Créalas en «Áreas y almacenes».", color = Muted)
            salesAreas.forEach { area ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                        areas = if (area.id in areas) areas - area.id else areas + area.id
                        users.setLocations(seller.id, areas, adminId)
                        notice = "Áreas guardadas" to false
                        onChanged()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(area.id in areas, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = ColmadoColors.Blue))
                    Text(area.name, color = ColmadoColors.NavyText, fontSize = 15.sp)
                }
            }
        }
        AdminCard {
            SectionTitle("Restablecer PIN", "Si ${if (producer) "el elaborador" else "el vendedor"} olvidó su PIN, asígnale uno nuevo")
            Field("Nuevo PIN (4 a 6 cifras)", newPin, { newPin = it.filter(Char::isDigit).take(6) }, keyboard = KeyboardType.NumberPassword, secret = true)
            ActionButton("Asignar PIN", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = newPin.length >= 4) {
                val error = users.resetPin(seller.id, newPin, adminId)
                notice = (error ?: "PIN restablecido") to (error != null)
                if (error == null) newPin = ""
            }
        }
        AdminCard {
            val who = if (producer) "Elaborador" else "Vendedor"
            SectionTitle(if (active) "Desactivar ${who.lowercase()}" else "$who desactivado", "No puede entrar en Colmado, pero su historial se conserva")
            ActionButton(
                if (active) "Desactivar" else "Reactivar",
                Modifier.fillMaxWidth(),
                color = if (active) Danger else Success,
            ) {
                users.setActive(seller.id, !active, adminId)
                notice = (if (active) "$who desactivado" else "$who reactivado") to false
                onChanged()
            }
        }
    }
}
