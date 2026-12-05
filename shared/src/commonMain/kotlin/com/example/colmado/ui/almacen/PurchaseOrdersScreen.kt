package com.example.colmado.ui.almacen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.OrderLineInput
import com.example.colmado.data.PurchaseOrderService
import com.example.colmado.data.Qty
import com.example.colmado.data.Quantities
import com.example.colmado.data.SupplierService
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.ProductsFull
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.rememberShareText
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.theme.ColmadoColors

private sealed interface PoMode {
    data object List : PoMode
    data object New : PoMode
    data class Detail(val id: String) : PoMode
}

/** Almacén → Órdenes de compra: pedidos a proveedores y su recepción (total o parcial). */
@Composable
fun PurchaseOrdersScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val orders = remember { PurchaseOrderService(db, deviceCode) }
    var mode by remember { mutableStateOf<PoMode>(PoMode.List) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var version by remember { mutableIntStateOf(0) }

    when (val m = mode) {
        PoMode.New -> {
            PlatformBackHandler { mode = PoMode.List }
            NewOrder(session, db, deviceCode, onCancel = { mode = PoMode.List }) { id, msg -> notice = msg to false; version++; mode = PoMode.Detail(id) }
        }
        is PoMode.Detail -> {
            PlatformBackHandler { mode = PoMode.List; notice = null }
            OrderDetail(m.id, session, db, deviceCode, notice, onBack = { mode = PoMode.List; notice = null }) { msg, err -> notice = msg to err; version++ }
        }
        PoMode.List -> AlmacenScaffold("Órdenes de compra", onBack) {
            val all = remember(version) { orders.list() }
            val suppliers = remember(version) { SupplierService(db, deviceCode).all().associateBy { it.id } }
            notice?.let { Notice(it.first, it.second) }
            ActionButton("+ Nueva orden de compra", Modifier.fillMaxWidth()) { notice = null; mode = PoMode.New }
            if (all.isEmpty()) Text("Aún no hay órdenes de compra.", color = Muted)
            all.forEach { o ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { notice = null; mode = PoMode.Detail(o.id) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(orders.number(o), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
                            Text(orderStatusLabel(o.status), color = orderStatusColor(o.status), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(orderStatusColor(o.status).copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp))
                        }
                        Text(o.supplier_id?.let { suppliers[it]?.name } ?: "Sin proveedor", color = ColmadoColors.NavyText, fontSize = 13.sp)
                        Text(formatDateTime(o.created_at) + (o.expected_on?.let { " · llega $it" } ?: ""), color = Muted, fontSize = 12.sp)
                    }
                    Text(orders.totalOf(o.id).money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

private class OrderEditLine(val product: ProductsFull) {
    var qty by mutableStateOf("")
    var cost by mutableStateOf(if (product.cost_cents > 0) product.cost_cents.centsText() else "")
}

@Composable
private fun NewOrder(session: Session, db: ColmadoDatabase, deviceCode: String, onCancel: () -> Unit, onCreated: (String, String) -> Unit) {
    val orders = remember { PurchaseOrderService(db, deviceCode) }
    val ops = remember { OperationsService(db, deviceCode) }
    val supplierService = remember { SupplierService(db, deviceCode) }
    var suppliersVersion by remember { mutableIntStateOf(0) }
    val suppliers = remember(suppliersVersion) { supplierService.all() }
    val warehouses = remember { ops.locations().filter { it.kind != "SALES_AREA" } }
    var supplierId by remember { mutableStateOf<String?>(null) }
    var locationId by remember { mutableStateOf(warehouses.firstOrNull()?.id) }
    var expected by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var newSupplier by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf<OrderEditLine>() }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlmacenScaffold("Nueva orden de compra", onBack = onCancel) {
        AdminCard {
            ChoiceRow("Proveedor") {
                Choice("Sin indicar", supplierId == null) { supplierId = null }
                suppliers.forEach { s -> Choice(s.name, supplierId == s.id) { supplierId = s.id } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field("Nuevo proveedor", newSupplier, { newSupplier = it.take(60) }, Modifier.weight(1f), capitalize = true)
                ActionButton("Añadir", Modifier.width(96.dp), color = ColmadoColors.Blue, enabled = newSupplier.isNotBlank()) {
                    supplierService.add(newSupplier, null, null, session.user.id).fold({ supplierId = it; newSupplier = ""; suppliersVersion++ }, { error = it.message })
                }
            }
            if (warehouses.size > 1) ChoiceRow("Se recibe en") { warehouses.forEach { l -> Choice(l.name, locationId == l.id) { locationId = l.id } } }
            Field("Fecha prevista de llegada (opcional)", expected, { expected = it.take(20) })
        }
        AdminCard {
            SectionTitle("Productos", if (lines.isEmpty()) "Añade lo que vas a pedir" else "${lines.size} productos")
            lines.forEach { l ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProductThumb(l.product.image_path, l.product.category_name, size = 36.dp)
                        Text(l.product.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("✕", color = Danger, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { lines.remove(l) }.padding(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Cantidad (${l.product.unit_abbr})", l.qty, { l.qty = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                        Field("Costo unitario", l.cost, { l.cost = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                    }
                }
            }
            ActionButton("+ Añadir producto", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) { picking = true }
            val total = lines.sumOf { (Quantities.parse(it.qty) ?: 0) * (parseCents(it.cost) ?: 0) / Qty.ONE }
            if (lines.isNotEmpty()) Row {
                Text("Total estimado", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(total.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
        }
        AdminCard {
            Field("Notas (opcional)", notes, { notes = it.take(200) })
            Notice(error, true)
            ActionButton("Crear orden", Modifier.fillMaxWidth(), enabled = lines.isNotEmpty() && locationId != null) {
                val parsed = lines.map { l ->
                    val qty = Quantities.parse(l.qty, l.product.unit_decimals == 1L) ?: return@ActionButton run { error = "Revisa la cantidad de «${l.product.name}»" }
                    val cost = if (l.cost.isBlank()) 0L else parseCents(l.cost) ?: return@ActionButton run { error = "Revisa el costo de «${l.product.name}»" }
                    OrderLineInput(l.product.id, qty, cost)
                }
                orders.create(supplierId, locationId!!, expected.ifBlank { null }, notes, parsed, session.user.id).fold(
                    { id -> onCreated(id, "Orden ${orders.number(orders.byId(id)!!)} creada") }, { error = it.message },
                )
            }
        }
    }
    if (picking) ProductPicker(
        ops = ops, db = db, deviceCode = deviceCode, origin = null, allowCreate = false,
        onPick = { p -> if (lines.none { it.product.id == p.id }) lines.add(OrderEditLine(p)); picking = false },
        onCreate = { }, onDismiss = { picking = false },
    )
}

@Composable
private fun OrderDetail(
    id: String, session: Session, db: ColmadoDatabase, deviceCode: String, notice: Pair<String, Boolean>?,
    onBack: () -> Unit, onChanged: (String, Boolean) -> Unit,
) {
    val orders = remember { PurchaseOrderService(db, deviceCode) }
    val ops = remember { OperationsService(db, deviceCode) }
    var version by remember { mutableIntStateOf(0) }
    val order = remember(version) { orders.byId(id) } ?: return
    val lines = remember(version) { orders.lines(id) }
    val supplier = remember(version) { order.supplier_id?.let { SupplierService(db, deviceCode).byId(it) } }
    val receptions = remember(version) { orders.receptions(id) }
    val received = remember(version) { mutableStateMapOf<String, String>() }
    var receiving by remember { mutableStateOf(false) }
    val share = rememberShareText("Enviar pedido")
    val business = LocalLicenseAccess.current.license?.business
    val open = order.status == "OPEN" || order.status == "PARTIAL"

    AlmacenScaffold(orders.number(order), onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Orden de compra", color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(orderStatusLabel(order.status), color = orderStatusColor(order.status), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(orderStatusColor(order.status).copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp))
            }
            InfoLine("Proveedor", supplier?.name ?: "Sin indicar")
            supplier?.phone?.let { InfoLine("Teléfono", it) }
            InfoLine("Se recibe en", ops.locationName(order.location_id))
            InfoLine("Creada", formatDateTime(order.created_at))
            order.expected_on?.let { InfoLine("Llega", it) }
            order.notes?.let { InfoLine("Notas", it) }
        }
        AdminCard {
            SectionTitle("Productos")
            lines.forEach { l ->
                val pendingQty = l.qty_milli - l.received_milli
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(l.product_name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text((l.qty_milli * l.unit_cost_cents / Qty.ONE).money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Pedido ${Quantities.format(l.qty_milli)} ${l.unit_abbr} a ${l.unit_cost_cents.money()} · recibido ${Quantities.format(l.received_milli)}" +
                            if (pendingQty > 0) " · faltan ${Quantities.format(pendingQty)}" else " ✓",
                        color = if (pendingQty > 0) Muted else Success, fontSize = 12.sp,
                    )
                    if (receiving && pendingQty > 0) {
                        Field("Llegó ahora (${l.unit_abbr})", received[l.id] ?: Quantities.format(pendingQty),
                            { received[l.id] = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9) }, keyboard = KeyboardType.Decimal)
                    }
                }
            }
            Row {
                Text("Total", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(orders.totalOf(id).money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
        }
        if (open) {
            if (!receiving) ActionButton("Recibir mercancía", Modifier.fillMaxWidth(), color = Success) { receiving = true }
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Volver", Modifier.weight(1f), color = Muted) { receiving = false }
                ActionButton("Confirmar entrada", Modifier.weight(1f), color = Success) {
                    val quantities = lines.filter { it.qty_milli > it.received_milli }.associate { l ->
                        val text = received[l.id] ?: Quantities.format(l.qty_milli - l.received_milli)
                        l.id to (Quantities.parse(text, l.unit_decimals == 1L) ?: -1L)
                    }
                    if (quantities.values.any { it < 0 }) { onChanged("Revisa las cantidades recibidas", true); return@ActionButton }
                    when (val r = orders.receive(id, quantities, session.user.id)) {
                        is OperationResult.Done -> onChanged("Entrada ${r.number} registrada", false)
                        is OperationResult.Failed -> onChanged(r.message, true)
                    }
                    receiving = false; received.clear(); version++
                }
            }
        }
        ActionButton("Enviar pedido al proveedor", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
            share(buildString {
                business?.let { appendLine(it) }
                appendLine("Pedido ${orders.number(order)}")
                order.expected_on?.let { appendLine("Para el $it") }
                appendLine()
                lines.forEach { l -> appendLine("• ${l.product_name}: ${Quantities.format(l.qty_milli)} ${l.unit_abbr}") }
                order.notes?.let { appendLine(); appendLine(it) }
                append("Gracias.")
            })
        }
        if (receptions.isNotEmpty()) AdminCard {
            SectionTitle("Recepciones")
            receptions.forEach { d -> InfoLine(ops.number(d), formatDateTime(d.created_at) + " · " + d.total_cents.money()) }
        }
        if (open) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextLink("Cancelar la orden", Danger) {
                val e = orders.cancel(id, session.user.id)
                onChanged(e ?: "Orden cancelada", e != null); version++
            }
        }
    }
}

@Composable
internal fun InfoLine(label: String, value: String) {
    Row {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(0.4f))
        Text(value, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.6f))
    }
}
