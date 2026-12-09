package com.example.colmado.ui.almacen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.AlertsService
import com.example.colmado.data.expiring
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductFigure
import com.example.colmado.data.ProductService
import com.example.colmado.data.PurchaseOrderService
import com.example.colmado.data.Qty
import com.example.colmado.data.Quantities
import com.example.colmado.data.ReportsService
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.localMonthStart
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.theme.ColmadoColors

// ---------------------------------------------------------------- Reportes

private val periods = listOf("Hoy", "Ayer", "7 días", "Este mes", "Mes pasado", "Todo")

private fun periodRange(index: Int, now: Long): Pair<Long, Long> = when (index) {
    0 -> localDayStart(now) to Long.MAX_VALUE
    1 -> localDayStart(now, -1) to localDayStart(now)
    2 -> localDayStart(now, -6) to Long.MAX_VALUE
    3 -> localMonthStart(now) to Long.MAX_VALUE
    4 -> localMonthStart(now, -1) to localMonthStart(now)
    else -> 0L to Long.MAX_VALUE
}

/** Almacén → Reportes: ventas y ganancia, entradas y salidas, pérdidas y productos destacados por período. */
@Composable
fun ReportsScreen(db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val reports = remember { ReportsService(db, deviceCode) }
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    var period by remember { mutableIntStateOf(0) }
    val report = remember(period, dataVersion) { periodRange(period, nowMillis()).let { (from, to) -> reports.period(from, to) } }
    val inventoryValue = remember(dataVersion) {
        val products = ProductService(db, deviceCode).all().associateBy { it.id }
        db.stockQueries.allStock().executeAsList().filter { it.qty_milli > 0 }
            .sumOf { s -> s.qty_milli * (products[s.product_id]?.cost_cents ?: 0) / Qty.ONE }
    }

    AlmacenScaffold("Reportes", onBack) {
        ChoiceRow(null) { periods.forEachIndexed { i, p -> Choice(p, period == i) { period = i } } }
        AdminCard {
            SectionTitle("Ventas")
            BigFigure("Vendido", report.salesCents.money(), ColmadoColors.NavyText)
            InfoLine("Costo de lo vendido", report.costOfSalesCents.money())
            InfoLine("Ganancia bruta", report.grossProfitCents.money())
            if (report.salesCents > 0) InfoLine("Margen", "${report.grossProfitCents * 100 / report.salesCents} %")
            if (report.returnsCents > 0) InfoLine("Devoluciones", "-" + report.returnsCents.money())
        }
        AdminCard {
            SectionTitle("Movimientos (al costo)")
            InfoLine("Entradas (compras y recepciones)", report.entriesCents.money())
            InfoLine("Salidas (consumo, mermas, a proveedores)", report.exitsCents.money())
            InfoLine("Valor del inventario actual", inventoryValue.money())
        }
        AdminCard {
            SectionTitle("Pérdidas")
            BigFigure("Total perdido", report.totalLossCents.money(), if (report.totalLossCents > 0) Danger else Success)
            InfoLine("Mermas y dañados", report.shrinkageCents.money())
            InfoLine("Faltantes en conteos", report.countLossCents.money())
            if (report.countGainCents > 0) InfoLine("Sobrantes en conteos", "+" + report.countGainCents.money())
        }
        FigureList("Más vendidos", report.topSold, emptyText = "Sin ventas en este período.") { it.amountCents.money() }
        FigureList("Menos vendidos (con existencias)", report.leastSold, emptyText = "Nada que mostrar.") { if (it.qtyMilli == 0L) "sin ventas" else it.amountCents.money() }
        FigureList("Productos con más pérdidas", report.losses, emptyText = "Sin pérdidas en este período.") { "-" + it.amountCents.money() }
    }
}

@Composable
private fun BigFigure(label: String, value: String, color: Color) {
    Column {
        Text(label, color = Muted, fontSize = 13.sp)
        Text(value, color = color, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun FigureList(title: String, items: List<ProductFigure>, emptyText: String, amount: (ProductFigure) -> String) {
    AdminCard {
        SectionTitle(title)
        if (items.isEmpty()) Text(emptyText, color = Muted)
        items.forEachIndexed { i, f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}.", color = Muted, modifier = Modifier.padding(end = 8.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Quantities.format(f.qtyMilli)} ${f.unit}", color = Muted, fontSize = 12.sp)
                }
                Text(amount(f), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---------------------------------------------------------------- Alertas

/** Almacén → Alertas: agotados, bajo mínimo, transferencias por confirmar y pedidos por recibir. */
@Composable
fun AlertsScreen(db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit, userId: String? = null, onOpen: (AlmacenFeature) -> Unit) {
    val alerts = remember { AlertsService(db, deviceCode) }
    val ops = remember { OperationsService(db, deviceCode) }
    val orders = remember { PurchaseOrderService(db, deviceCode) }
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    val stock = remember(dataVersion) { alerts.stock() }
    val transfers = remember(dataVersion) { alerts.pendingTransfers() }
    val pendingOrders = remember(dataVersion) { alerts.pendingOrders() }
    val expiring = remember(dataVersion) { alerts.expiring(com.example.colmado.platform.todayIso()) }
    var marginVersion by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val margins = remember(dataVersion, marginVersion) { alerts.lowMargins() }
    var marginNotice by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val minMargin = remember(dataVersion) { com.example.colmado.data.WarehouseSettings(db, deviceCode).minMarginBp() }

    AlmacenScaffold("Alertas", onBack) {
        marginNotice?.let { com.example.colmado.ui.admin.Notice(it, false) }
        if (stock.isEmpty() && transfers.isEmpty() && pendingOrders.isEmpty() && expiring.isEmpty() && margins.isEmpty()) {
            AdminCard { Text("Todo en orden: no hay alertas.", color = Success, fontWeight = FontWeight.Bold) }
        }
        val expired = expiring.filter { it.expired }
        val soon = expiring.filter { !it.expired }
        if (expired.isNotEmpty()) AlertCard("Vencidos (${expired.size})", Danger) {
            expired.forEach { a -> AlertRow(a.name, "Venció el ${com.example.colmado.data.IsoDates.toDayMonthYear(a.expiresOn)}", "${Quantities.format(a.qtyMilli)} ${a.unit}", Danger) }
        }
        if (soon.isNotEmpty()) AlertCard("Próximos a vencer (${soon.size})", Warning) {
            soon.forEach { a ->
                val cuando = when (a.daysLeft) { 0L -> "hoy"; 1L -> "mañana"; else -> "en ${a.daysLeft} días" }
                AlertRow(a.name, "Vence $cuando (${com.example.colmado.data.IsoDates.toDayMonthYear(a.expiresOn)})", "${Quantities.format(a.qtyMilli)} ${a.unit}", Warning)
            }
        }
        // Margen bajo: el costo subió (precios variables) y el precio de venta se quedó atrás
        if (margins.isNotEmpty()) AlertCard("Margen bajo (${margins.size}) · mínimo ${com.example.colmado.data.Percent.format(minMargin)}", Warning) {
            Text("El costo subió y el precio no. Pon el precio sugerido o cámbialo en Productos.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            margins.forEach { m ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Costo ${m.costCents.money()} · precio ${m.priceCents.money()} · margen ${if (m.marginBp < 0) "-" else ""}${com.example.colmado.data.Percent.format(kotlin.math.abs(m.marginBp))}",
                            color = if (m.marginBp < 0) Danger else Muted, fontSize = 12.sp,
                        )
                    }
                    if (userId != null) Text(
                        "Poner ${m.suggestedCents.money()}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Success)
                            .clickable { alerts.applyPrice(m.productId, m.suggestedCents, userId); marginNotice = "«${m.name}» ahora se vende a ${m.suggestedCents.money()}"; marginVersion++ }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) else Text("Sugerido ${m.suggestedCents.money()}", color = Success, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            if (userId != null && margins.size > 1) Text(
                "Poner todos los precios sugeridos", color = Success, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(8.dp)).clickable {
                    margins.forEach { alerts.applyPrice(it.productId, it.suggestedCents, userId) }
                    marginNotice = "Precios actualizados en ${margins.size} productos"; marginVersion++
                }.padding(vertical = 4.dp),
            )
        }
        val soldOut = stock.filter { it.soldOut }
        val low = stock.filter { !it.soldOut }
        if (soldOut.isNotEmpty()) AlertCard("Agotados (${soldOut.size})", Danger) {
            soldOut.forEach { a -> AlertRow(a.name, a.location, "0 ${a.unit}", Danger) }
        }
        if (low.isNotEmpty()) AlertCard("Por debajo del mínimo (${low.size})", Warning) {
            low.forEach { a -> AlertRow(a.name, "${a.location} · mínimo ${Quantities.format(a.minMilli)}", "${Quantities.format(a.qtyMilli)} ${a.unit}", Warning) }
        }
        if (transfers.isNotEmpty()) AlertCard("Transferencias por confirmar (${transfers.size})", ColmadoColors.Blue, onClick = { onOpen(AlmacenFeature.Transferencias) }) {
            transfers.forEach { d ->
                AlertRow(ops.number(d), "${ops.locationName(d.location_from_id)} → ${ops.locationName(d.location_to_id)}", formatDateTime(d.created_at), ColmadoColors.Blue)
            }
        }
        if (pendingOrders.isNotEmpty()) AlertCard("Pedidos por recibir (${pendingOrders.size})", ColmadoColors.Blue, onClick = { onOpen(AlmacenFeature.OrdenesCompra) }) {
            pendingOrders.forEach { o ->
                AlertRow(orders.number(o), orderStatusLabel(o.status) + (o.expected_on?.let { " · para $it" } ?: ""), orders.totalOf(o.id).money(), orderStatusColor(o.status))
            }
        }
        Text("Para los vencimientos, indica la fecha del lote al registrar la entrada. Se supone que sale primero lo más antiguo.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun AlertCard(title: String, color: Color, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = color, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            if (onClick != null) Text("Abrir ›", color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
private fun AlertRow(title: String, subtitle: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
