package com.example.colmado.ui.almacen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.OperationsService
import com.example.colmado.data.PurchaseOrderService
import com.example.colmado.data.Quantities
import com.example.colmado.data.SupplierService
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.theme.ColmadoColors

/** Almacén → Proveedores: contactos, compras recibidas, órdenes y productos que suministran. */
@Composable
fun SuppliersScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val suppliers = remember { SupplierService(db, deviceCode) }
    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) } // id o "new"
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    selected?.let { id ->
        PlatformBackHandler { selected = null }
        SupplierDetail(id, session, db, deviceCode, onDone = { msg -> selected = null; notice = msg?.let { it to false }; version++ })
        return
    }

    val all = remember(version) { suppliers.all() }
    AlmacenScaffold("Proveedores", onBack) {
        notice?.let { Notice(it.first, it.second) }
        ActionButton("+ Nuevo proveedor", Modifier.fillMaxWidth()) { notice = null; selected = "new" }
        if (all.isEmpty()) Text("Aún no hay proveedores. También se crean al registrar una compra.", color = Muted)
        all.forEach { p ->
            val purchases = remember(p.id, version) { suppliers.purchases(p.id).filter { it.status == "CONFIRMED" } }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { notice = null; selected = p.id }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text(listOfNotNull(p.phone, "${purchases.size} compras").joinToString(" · "), color = Muted, fontSize = 12.sp)
                }
                Text(purchases.sumOf { it.total_cents }.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun SupplierDetail(id: String, session: Session, db: ColmadoDatabase, deviceCode: String, onDone: (String?) -> Unit) {
    val suppliers = remember { SupplierService(db, deviceCode) }
    val ops = remember { OperationsService(db, deviceCode) }
    val orders = remember { PurchaseOrderService(db, deviceCode) }
    val party = remember { if (id == "new") null else suppliers.byId(id) }
    var name by remember { mutableStateOf(party?.name ?: "") }
    var phone by remember { mutableStateOf(party?.phone ?: "") }
    var notes by remember { mutableStateOf(party?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    AlmacenScaffold(party?.name ?: "Nuevo proveedor", onBack = { onDone(null) }) {
        AdminCard {
            Field("Nombre", name, { name = it.take(60); error = null }, capitalize = true)
            Field("Teléfono", phone, { phone = it.filter { c -> c.isDigit() || c in "+ -" }.take(20) }, keyboard = KeyboardType.Phone)
            Field("Notas (qué vende, días de entrega…)", notes, { notes = it.take(200) })
            Notice(error, true)
            ActionButton(if (party == null) "Crear proveedor" else "Guardar", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) {
                if (party == null) suppliers.add(name, phone, notes, session.user.id).fold({ onDone("Proveedor «${name.trim()}» creado") }, { error = it.message })
                else suppliers.update(party.id, name, phone, notes, session.user.id).let { if (it == null) onDone("Proveedor guardado") else error = it }
            }
            if (party != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextLink("Quitar de la lista", Danger) { suppliers.remove(party.id, session.user.id); onDone("«${party.name}» quitado") }
            }
        }
        if (party != null) {
            val products = remember { suppliers.productsSupplied(party.id) }
            if (products.isNotEmpty()) AdminCard {
                SectionTitle("Productos que suministra")
                products.forEach { (name, qty, cost) ->
                    Row {
                        Text(name, color = ColmadoColors.NavyText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${Quantities.format(qty)} · último ${cost.money()}", color = Muted, fontSize = 13.sp)
                    }
                }
            }
            val purchases = remember { suppliers.purchases(party.id) }
            AdminCard {
                SectionTitle("Compras recibidas (${purchases.size})")
                if (purchases.isEmpty()) Text("Ninguna todavía.", color = Muted)
                purchases.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ops.number(d), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                            Text(formatDateTime(d.created_at), color = Muted, fontSize = 12.sp)
                        }
                        StatusChip(d.status, Modifier.padding(end = 8.dp))
                        Text(d.total_cents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    }
                }
            }
            val supplierOrders = remember { db.purchasingQueries.ordersOfSupplier(party.id).executeAsList() }
            if (supplierOrders.isNotEmpty()) AdminCard {
                SectionTitle("Órdenes de compra (${supplierOrders.size})")
                supplierOrders.forEach { o ->
                    Row {
                        Text(orders.number(o), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(orderStatusLabel(o.status), color = orderStatusColor(o.status), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

internal fun orderStatusLabel(status: String) = when (status) {
    "OPEN" -> "Pendiente"
    "PARTIAL" -> "Recibida en parte"
    "RECEIVED" -> "Recibida"
    else -> "Cancelada"
}

internal fun orderStatusColor(status: String) = when (status) {
    "OPEN" -> Warning
    "PARTIAL" -> ColmadoColors.Blue
    "RECEIVED" -> Success
    else -> Danger
}
