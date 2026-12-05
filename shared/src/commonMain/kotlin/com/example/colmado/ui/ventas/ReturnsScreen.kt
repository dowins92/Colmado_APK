package com.example.colmado.ui.ventas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.OperationResult
import com.example.colmado.data.Quantities
import com.example.colmado.data.ReturnItem
import com.example.colmado.data.ReturnReasons
import com.example.colmado.data.ReturnsService
import com.example.colmado.data.SalesService
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.localMonthStart
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.almacen.Choice
import com.example.colmado.ui.almacen.ChoiceRow
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money

private val Muted = Color(0xFF6B7A99)
private val Danger = Color(0xFFD93025)
private val Warning = Color(0xFFE08A00)

private sealed interface ReturnMode {
    data object List : ReturnMode
    data object PickSale : ReturnMode
    data class Items(val saleId: String) : ReturnMode
    data class Detail(val id: String) : ReturnMode
}

/** Área de Venta → Devoluciones: lista, nueva devolución (elegir venta → productos) y detalle. */
@Composable
fun ReturnsScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val returns = remember { ReturnsService(db, deviceCode) }
    val sales = remember { SalesService(db, deviceCode) }
    var mode by remember { mutableStateOf<ReturnMode>(ReturnMode.List) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var version by remember { mutableIntStateOf(0) }
    // El vendedor trabaja con su área; el administrador, con todas
    val areaId = if (session.isAdmin) null else session.location?.id
    val canRegister = remember { returns.canRegister(session.user.id) }

    when (val m = mode) {
        ReturnMode.List -> ReturnsList(returns, areaId, version, canRegister, notice,
            onBack = onBack,
            onNew = { notice = null; mode = ReturnMode.PickSale },
            onOpen = { notice = null; mode = ReturnMode.Detail(it) })
        ReturnMode.PickSale -> {
            PlatformBackHandler { mode = ReturnMode.List }
            PickSale(sales, areaId, onBack = { mode = ReturnMode.List }) { mode = ReturnMode.Items(it) }
        }
        is ReturnMode.Items -> {
            PlatformBackHandler { mode = ReturnMode.PickSale }
            ReturnItems(m.saleId, returns, sales, session, onBack = { mode = ReturnMode.PickSale }) { id, msg ->
                notice = msg to false; version++; mode = ReturnMode.Detail(id)
            }
        }
        is ReturnMode.Detail -> {
            PlatformBackHandler { mode = ReturnMode.List; notice = null }
            ReturnDetail(m.id, returns, notice, onBack = { mode = ReturnMode.List; notice = null })
        }
    }
}

@Composable
private fun ReturnsList(
    returns: ReturnsService, areaId: String?, version: Int, canRegister: Boolean, notice: Pair<String, Boolean>?,
    onBack: () -> Unit, onNew: () -> Unit, onOpen: (String) -> Unit,
) {
    var period by rememberSaveable { mutableIntStateOf(0) } // 0 hoy, 1 últimos 7 días, 2 este mes
    val now = nowMillis()
    val from = when (period) { 0 -> localDayStart(now); 1 -> localDayStart(now, -6); else -> localMonthStart(now) }
    val list = remember(version, period, areaId) { returns.returns(from, localDayStart(now, 1), areaId) }
    VentasScaffold("Devoluciones", onBack) {
        notice?.let { Notice(it.first, it.second) }
        if (canRegister) ActionButton("+ Nueva devolución", Modifier.fillMaxWidth(), onClick = onNew)
        else Notice("Para registrar devoluciones necesitas el permiso del administrador.", true)
        ChoiceRow(null) {
            listOf("Hoy", "Últimos 7 días", "Este mes").forEachIndexed { i, label -> Choice(label, period == i, ColmadoColors.Blue) { period = i } }
        }
        val total = list.filter { it.doc.status == "CONFIRMED" }.sumOf { it.refundCents }
        AdminCard {
            Text("Devuelto a los clientes", color = Muted, fontSize = 13.sp)
            Text(total.money(), color = ColmadoColors.NavyText, fontSize = 26.sp, fontWeight = FontWeight.Black)
            Text("${list.size} ${if (list.size == 1) "devolución" else "devoluciones"}", color = Muted, fontSize = 13.sp)
        }
        if (list.isEmpty()) Text("No hay devoluciones en este período.", color = Muted)
        list.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { onOpen(r.doc.id) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.number, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text("${r.saleNumber?.let { "De $it · " } ?: ""}${r.doc.reason ?: ""}", color = ColmadoColors.NavyText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${formatDateTime(r.doc.created_at)} · ${r.user}", color = Muted, fontSize = 12.sp)
                }
                Text("-" + r.refundCents.money(), color = Danger, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Paso 1: elegir la venta (búsqueda por comprobante; ventas de los últimos 7 días). */
@Composable
private fun PickSale(sales: SalesService, areaId: String?, onBack: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val now = nowMillis()
    val recent = remember(areaId) { sales.sales(localDayStart(now, -6), localDayStart(now, 1), areaId).filterNot { it.cancelled } }
    VentasScaffold("¿De qué venta?", onBack) {
        Field("Buscar por comprobante o producto", query, { query = it })
        val q = query.trim().lowercase()
        val shown = recent.filter { s -> q.isEmpty() || s.number.lowercase().contains(q) || s.lines.any { it.product_name.lowercase().contains(q) } }
        Text("Ventas de los últimos 7 días", color = Muted, fontSize = 13.sp)
        if (shown.isEmpty()) Text("No hay ventas que coincidan.", color = Muted)
        shown.forEach { s ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { onPick(s.doc.id) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(s.number, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text(s.lines.joinToString(", ") { it.product_name }, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formatDateTime(s.doc.created_at), color = Muted, fontSize = 12.sp)
                }
                Text(s.doc.total_cents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Paso 2: qué productos y cuántos devuelve, si están dañados, motivo e importe. */
@Composable
private fun ReturnItems(
    saleId: String, returns: ReturnsService, sales: SalesService, session: Session,
    onBack: () -> Unit, onDone: (String, String) -> Unit,
) {
    val sale = remember { sales.sale(saleId) } ?: return
    val lines = remember { returns.returnable(saleId) }
    val qty = remember { mutableStateMapOf<String, String>() }
    val damaged = remember { mutableStateMapOf<String, Boolean>() }
    var reason by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val items = lines.mapNotNull { l ->
        val text = qty[l.productId].orEmpty()
        if (text.isBlank()) null else Quantities.parse(text, l.decimals)?.let { ReturnItem(l.productId, it, damaged[l.productId] == true) }
    }
    val invalid = lines.any { l -> val t = qty[l.productId].orEmpty(); t.isNotBlank() && Quantities.parse(t, l.decimals).let { it == null || it > l.availableMilli } }
    val refund = if (invalid) 0 else returns.refundFor(sale.doc, items, lines)

    VentasScaffold("Devolución de ${sale.number}", onBack) {
        AdminCard {
            Text("Venta ${sale.number} · ${formatDateTime(sale.doc.created_at)}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
            Text("Total ${sale.doc.total_cents.money()}" + if (sale.doc.discount_cents > 0) " · descuento ${sale.doc.discount_cents.money()}" else "", color = Muted, fontSize = 13.sp)
        }
        AdminCard {
            SectionTitle("¿Qué devuelve?", "Escribe la cantidad de cada producto que devuelve")
            lines.forEach { l ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(l.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text(
                        "Vendido ${Quantities.format(l.soldMilli)} ${l.unit} a ${l.unitPriceCents.money()}" +
                            (if (l.returnedMilli > 0) " · ya devuelto ${Quantities.format(l.returnedMilli)}" else ""),
                        color = Muted, fontSize = 12.sp,
                    )
                    if (l.availableMilli <= 0) {
                        Text("Ya se devolvió todo", color = Warning, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Field("Devuelve (máx. ${Quantities.format(l.availableMilli)})", qty[l.productId].orEmpty(),
                            { qty[l.productId] = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(8); error = null },
                            Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Dañado", color = Muted, fontSize = 12.sp)
                            Switch(damaged[l.productId] == true, { damaged[l.productId] = it }, colors = SwitchDefaults.colors(checkedTrackColor = Danger))
                        }
                    }
                }
            }
            Text("«Dañado»: no vuelve a la venta; se da de baja como merma.", color = Muted, fontSize = 12.sp)
        }
        AdminCard {
            ChoiceRow("Motivo") { ReturnReasons.all.forEach { r -> Choice(r, reason == r, ColmadoColors.Blue) { reason = r; error = null } } }
            Field("Notas (opcional)", notes, { notes = it.take(160) })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Devolver al cliente", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(refund.money(), color = Danger, fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
            if (sale.doc.discount_cents > 0) Text("Se descuenta la parte proporcional del descuento de la venta.", color = Muted, fontSize = 12.sp)
            if (invalid) Notice("Revisa las cantidades: no pueden superar lo que queda por devolver.", true)
            Notice(error, true)
            ActionButton("Devolver ${refund.money()} en efectivo", Modifier.fillMaxWidth(), color = Danger, enabled = items.isNotEmpty() && !invalid && reason != null) {
                when (val r = returns.register(saleId, items, reason!!, notes, session.user.id)) {
                    is OperationResult.Done -> onDone(r.documentId, "Devolución ${r.number} registrada: entrega ${refund.money()} al cliente")
                    is OperationResult.Failed -> error = r.message
                }
            }
        }
    }
}

@Composable
private fun ReturnDetail(id: String, returns: ReturnsService, notice: Pair<String, Boolean>?, onBack: () -> Unit) {
    val record = remember { returns.record(id) } ?: return
    val lines = remember { returns.lines(id) }
    VentasScaffold(record.number, onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            Text("Devolución", color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            DetailLine("Venta", record.saleNumber ?: "—")
            DetailLine("Fecha", formatDateTime(record.doc.created_at))
            DetailLine("Registró", record.user)
            DetailLine("Área", record.area)
            DetailLine("Motivo", record.doc.reason ?: "—")
            record.doc.notes?.let { DetailLine("Notas", it) }
        }
        AdminCard {
            SectionTitle("Productos devueltos")
            lines.forEach { l ->
                Row {
                    Text(l.product_name, color = ColmadoColors.NavyText, modifier = Modifier.weight(1f))
                    Text("${Quantities.format(l.qty_milli)} ${l.unit_abbr}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                }
            }
            if (record.doc.discount_cents > 0) DetailLine("Descuento", "-" + record.doc.discount_cents.money())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Devuelto en efectivo", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(record.refundCents.money(), color = Danger, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
        Text(value, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.65f))
    }
}
