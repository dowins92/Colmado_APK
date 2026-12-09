package com.example.colmado.ui.elaboracion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductionService
import com.example.colmado.data.Quantities
import com.example.colmado.data.SupplyRequestService
import com.example.colmado.data.SupplyStatus
import com.example.colmado.data.rememberDataVersion
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Supply_request
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.formatDateTime
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.almacen.Choice
import com.example.colmado.ui.almacen.ChoiceRow
import com.example.colmado.ui.almacen.Danger
import com.example.colmado.ui.almacen.Muted
import com.example.colmado.ui.almacen.ProductPicker
import com.example.colmado.ui.almacen.Success
import com.example.colmado.ui.theme.ColmadoColors

private fun qtyInput(v: String) = v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9)

// ------------------------------------------------------------------ Enviar a venta

/**
 * Envía lo elaborado del área de elaboración a un área de venta (una salida «a venta o
 * elaboración»). El área de venta lo ve en Mercancía recibida y entra en su IPV.
 */
@Composable
internal fun SendToSaleScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ProductionService(db, deviceCode) }
    val ops = remember { OperationsService(db, deviceCode) }
    val areas = remember { workAreas(session, service) }
    val salesAreas = remember { ops.locations().filter { it.kind == "SALES_AREA" } }
    var fromId by rememberSaveable { mutableStateOf(areas.firstOrNull()?.id) }
    var toId by rememberSaveable { mutableStateOf(salesAreas.firstOrNull()?.id) }
    var version by remember { mutableIntStateOf(0) }
    val dataVersion = rememberDataVersion()
    val stock = remember(fromId, version, dataVersion) { fromId?.let { service.stockAt(it) } ?: emptyList() }
    var qty by remember(fromId, version) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var notes by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val readOnly = LocalLicenseAccess.current.readOnly

    ElabScaffold("Enviar a venta", onBack) {
        notice?.let { Notice(it.first, it.second) }
        if (areas.isEmpty()) { Notice("No tienes un área de elaboración asignada.", true); return@ElabScaffold }
        if (salesAreas.isEmpty()) { Notice("No hay áreas de venta.", true); return@ElabScaffold }
        AdminCard {
            if (areas.size > 1) ChoiceRow("Desde") { areas.forEach { a -> Choice(a.name, a.id == fromId, ElabGreen) { fromId = a.id; notice = null } } }
            ChoiceRow("¿A qué área de venta?") { salesAreas.forEach { a -> Choice(a.name, a.id == toId, ElabGreen) { toId = a.id } } }
        }
        AdminCard {
            SectionTitle("¿Qué se envía?", "Lo que hay en ${areas.firstOrNull { it.id == fromId }?.name ?: "el área"}; lo elaborado aparece primero")
            if (stock.isEmpty()) Text("No hay nada en el área todavía.", color = Muted, fontSize = 14.sp)
            stock.forEach { p ->
                val text = qty[p.productId] ?: ""
                val over = (Quantities.parse(text) ?: 0) > p.qtyMilli
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            (if (p.elaborated) "Elaborado · " else "") + "hay ${Quantities.format(p.qtyMilli)} ${p.unit}",
                            color = if (over) Danger else if (p.elaborated) ElabGreen else Muted, fontSize = 12.sp,
                        )
                    }
                    TextLink("Todo", ElabGreen) { qty = qty + (p.productId to Quantities.format(p.qtyMilli)); notice = null }
                    Field("Enviar (${p.unit})", text, { v -> qty = qty + (p.productId to qtyInput(v)); notice = null }, Modifier.width(130.dp), keyboard = KeyboardType.Decimal)
                }
            }
            if (stock.isNotEmpty()) {
                Field("Notas (opcional)", notes, { notes = it.take(120) })
                if (!readOnly) ActionButton("Enviar", Modifier.fillMaxWidth(), color = ElabGreen) {
                    val lines = stock.mapNotNull { p -> (Quantities.parse(qty[p.productId] ?: "") ?: 0).takeIf { it > 0 }?.let { p.productId to it } }
                    val to = toId ?: return@ActionButton
                    when (val r = service.sendToSale(fromId!!, to, lines, session.user.id, notes)) {
                        is OperationResult.Done -> {
                            notice = "${r.number}: enviado a ${salesAreas.firstOrNull { it.id == to }?.name}. Lo verán en Mercancía recibida." to false
                            notes = ""; version++
                        }
                        is OperationResult.Failed -> notice = r.message to true
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Pedidos de materias primas

/**
 * Pedidos al almacén. El elaborador pide lo que necesita su área y ve en qué quedó cada pedido;
 * el administrador los atiende (con una salida desde el almacén que elija) o los rechaza.
 */
@Composable
internal fun SupplyRequestsScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { SupplyRequestService(db, deviceCode) }
    val production = remember { ProductionService(db, deviceCode) }
    val areas = remember { workAreas(session, production) }
    var version by remember { mutableIntStateOf(0) }
    val dataVersion = rememberDataVersion()
    val list = remember(version, dataVersion) {
        service.list().filter { session.isAdmin || it.location_id in areas.map { a -> a.id } }
    }
    var creating by rememberSaveable { mutableStateOf(false) }
    var serving by remember { mutableStateOf<Supply_request?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val readOnly = LocalLicenseAccess.current.readOnly

    if (creating) {
        com.example.colmado.PlatformBackHandler { creating = false }
        NewRequestScreen(session, db, deviceCode, service, areas, onDone = { msg -> notice = msg to false; creating = false; version++ }, onBack = { creating = false })
        return
    }
    serving?.let { r ->
        com.example.colmado.PlatformBackHandler { serving = null }
        ServeRequestScreen(session, db, deviceCode, service, r, onDone = { msg -> notice = msg; serving = null; version++ }, onBack = { serving = null })
        return
    }

    ElabScaffold("Pedidos", onBack) {
        notice?.let { Notice(it.first, it.second) }
        if (session.isProducer && areas.isNotEmpty() && !readOnly) {
            ActionButton("+ Nuevo pedido al almacén", Modifier.fillMaxWidth(), color = ElabGreen) { creating = true; notice = null }
        }
        if (session.isAdmin) Text("Toca un pedido pendiente para atenderlo con una salida del almacén o rechazarlo.", color = Muted, fontSize = 13.sp)
        if (list.isEmpty()) Text("No hay pedidos.", color = Muted)
        list.forEach { r ->
            val status = SupplyStatus.of(r.status)
            val lines = remember(r.id, r.updated_at) { service.lines(r.id) }
            val canServe = session.isAdmin && status == SupplyStatus.PENDING && !readOnly
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .then(if (canServe) Modifier.clickable { serving = r; notice = null } else Modifier).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${service.number(r)} · ${production.productionAreas().firstOrNull { it.id == r.location_id }?.name ?: "—"}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                        Text("${formatDateTime(r.created_at)} · ${OperationsService(db, deviceCode).userName(r.user_id)}", color = Muted, fontSize = 12.sp)
                    }
                    StatusBadge(status)
                }
                lines.forEach { l -> Text("• ${Quantities.format(l.qtyMilli)} ${l.unit} de ${l.name}", color = ColmadoColors.NavyText, fontSize = 14.sp) }
                r.notes?.let { Text("Nota: $it", color = Muted, fontSize = 12.sp) }
                if (status == SupplyStatus.REJECTED) r.answer?.let { Text("Motivo: $it", color = Danger, fontSize = 12.sp) }
                if (status == SupplyStatus.SERVED) r.answered_at?.let { Text("Enviado el ${formatDateTime(it)}", color = Success, fontSize = 12.sp) }
                if (canServe) Text("Atender ›", color = ElabGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (status == SupplyStatus.PENDING && !readOnly && r.user_id == session.user.id) TextLink("Cancelar pedido", Danger) {
                    notice = service.cancel(r.id, session.user.id)?.let { it to true } ?: ("Pedido ${service.number(r)} cancelado" to false)
                    version++
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: SupplyStatus) {
    val color = when (status) {
        SupplyStatus.PENDING -> ColmadoColors.Orange
        SupplyStatus.SERVED -> Success
        SupplyStatus.REJECTED -> Danger
        SupplyStatus.CANCELLED -> Muted
    }
    Text(
        status.label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** El elaborador arma un pedido: materias primas y cantidades. */
@Composable
private fun NewRequestScreen(
    session: Session, db: ColmadoDatabase, deviceCode: String, service: SupplyRequestService,
    areas: List<com.example.colmado.db.Location>, onDone: (String) -> Unit, onBack: () -> Unit,
) {
    val ops = remember { OperationsService(db, deviceCode) }
    var areaId by rememberSaveable { mutableStateOf(areas.firstOrNull()?.id) }
    // Producto → (nombre, unidad, cantidad escrita)
    var lines by remember { mutableStateOf<List<Triple<String, Pair<String, String>, String>>>(emptyList()) }
    var notes by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    ElabScaffold("Nuevo pedido", onBack) {
        Notice(error, true)
        AdminCard {
            if (areas.size > 1) ChoiceRow("¿Para qué área?") { areas.forEach { a -> Choice(a.name, a.id == areaId, ElabGreen) { areaId = a.id } } }
            SectionTitle("Materias primas", "Lo que necesitas que te manden del almacén")
            if (lines.isEmpty()) Text("Añade lo que necesitas.", color = Muted, fontSize = 14.sp)
            lines.forEachIndexed { i, (id, info, text) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(info.first, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Field("Cantidad (${info.second})", text, { v -> lines = lines.toMutableList().also { it[i] = Triple(id, info, qtyInput(v)) }; error = null }, Modifier.width(140.dp), keyboard = KeyboardType.Decimal)
                    TextLink("Quitar", Danger) { lines = lines.filterIndexed { j, _ -> j != i } }
                }
            }
            TextLink("+ Añadir materia prima", ElabGreen) { picking = true }
            Field("Notas (opcional)", notes, { notes = it.take(120) })
            ActionButton("Enviar pedido", Modifier.fillMaxWidth(), color = ElabGreen, enabled = lines.isNotEmpty()) {
                val area = areaId ?: return@ActionButton
                val parsed = lines.map { (id, _, text) -> id to (Quantities.parse(text) ?: 0) }
                if (parsed.any { it.second <= 0 }) { error = "Indica la cantidad de cada materia prima"; return@ActionButton }
                service.create(area, parsed, notes, session.user.id).fold(
                    onSuccess = { id -> onDone("Pedido ${service.byId(id)?.let(service::number) ?: ""} enviado al almacén") },
                    onFailure = { error = it.message },
                )
            }
        }
    }
    if (picking) {
        ProductPicker(ops, db, deviceCode, origin = null, allowCreate = false,
            onPick = { p ->
                picking = false
                if (lines.none { it.first == p.id }) lines = lines + Triple(p.id, p.name to p.unit_abbr, "")
            },
            onCreate = {}, onDismiss = { picking = false })
    }
}

/** El administrador atiende un pedido: elige el almacén de origen y lo que manda de cada línea. */
@Composable
private fun ServeRequestScreen(
    session: Session, db: ColmadoDatabase, deviceCode: String, service: SupplyRequestService, request: Supply_request,
    onDone: (Pair<String, Boolean>) -> Unit, onBack: () -> Unit,
) {
    val ops = remember { OperationsService(db, deviceCode) }
    val origins = remember { ops.locations().filter { it.kind == "CENTRAL" || it.kind == "WAREHOUSE" } }
    var fromId by rememberSaveable { mutableStateOf(origins.firstOrNull { it.kind == "CENTRAL" }?.id ?: origins.firstOrNull()?.id) }
    val lines = remember { service.lines(request.id) }
    var qty by remember { mutableStateOf(lines.associate { it.id to Quantities.format(it.qtyMilli) }) }
    var error by remember { mutableStateOf<String?>(null) }
    var rejecting by remember { mutableStateOf(false) }
    val areaName = remember { ops.locationName(request.location_id) }

    ElabScaffold("Pedido ${service.number(request)}", onBack) {
        Notice(error, true)
        AdminCard {
            SectionTitle("Para $areaName", "Pedido por ${ops.userName(request.user_id)} el ${formatDateTime(request.created_at)}")
            request.notes?.let { Text("Nota: $it", color = Muted, fontSize = 13.sp) }
            if (origins.size > 1) ChoiceRow("¿Desde qué almacén?") { origins.forEach { o -> Choice(o.name, o.id == fromId, ElabGreen) { fromId = o.id; error = null } } }
        }
        AdminCard {
            SectionTitle("Lo que se envía", "Puedes mandar menos o dejar en 0 lo que no hay")
            lines.forEach { l ->
                val available = fromId?.let { ops.stockOf(l.productId, it) } ?: 0
                val sending = Quantities.parse(qty[l.id] ?: "") ?: 0
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Pide ${Quantities.format(l.qtyMilli)} ${l.unit} · hay ${Quantities.format(available)}", color = if (sending > available) Danger else Muted, fontSize = 12.sp)
                    }
                    Field("Enviar (${l.unit})", qty[l.id] ?: "", { v -> qty = qty + (l.id to qtyInput(v)); error = null }, Modifier.width(130.dp), keyboard = KeyboardType.Decimal)
                }
            }
            ActionButton("Enviar mercancía", Modifier.fillMaxWidth(), color = ElabGreen) {
                val from = fromId ?: return@ActionButton
                when (val r = service.serve(request.id, from, lines.associate { it.id to (Quantities.parse(qty[it.id] ?: "") ?: 0) }, session.user.id)) {
                    is OperationResult.Done -> onDone("Pedido atendido con la salida ${r.number}" to false)
                    is OperationResult.Failed -> error = r.message
                }
            }
            TextLink("Rechazar el pedido", Danger) { rejecting = true }
        }
    }
    if (rejecting) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejecting = false }, containerColor = Color.White,
            title = { Text("¿Rechazar el pedido?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
            text = { Column { Text("El elaborador verá el motivo.", color = Muted); Field("Motivo", reason, { reason = it.take(80) }) } },
            confirmButton = {
                TextButton(enabled = reason.isNotBlank(), onClick = {
                    rejecting = false
                    val err = service.reject(request.id, reason, session.user.id)
                    if (err != null) error = err else onDone("Pedido ${service.number(request)} rechazado" to false)
                }) { Text("Rechazar", color = Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { rejecting = false }) { Text("Volver") } },
        )
    }
}
