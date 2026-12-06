package com.example.colmado.ui.ventas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.OperationResult
import com.example.colmado.data.PaymentLabels
import com.example.colmado.data.PaymentMethod
import com.example.colmado.data.Quantities
import com.example.colmado.data.SaleRecord
import com.example.colmado.data.SalesService
import com.example.colmado.data.ReturnsService
import com.example.colmado.data.SalesSummary
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.localMonthStart
import com.example.colmado.platform.rememberShareText
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.almacen.Choice
import com.example.colmado.ui.almacen.ChoiceRow
import com.example.colmado.ui.modules.ModuleTopBar
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money
import kotlinx.coroutines.delay

private val Muted = Color(0xFF6B7A99)
private val Danger = Color(0xFFD93025)
private val Success = Color(0xFF1FA34A)
private val Warning = Color(0xFFE08A00)

private enum class Period(val label: String) { Yesterday("Ayer"), Week("Últimos 7 días"), Month("Este mes"), LastMonth("Mes anterior") }

/**
 * Área de Venta → Ventas realizadas: «Hoy» (resumen, más vendidos y ventas del día) e «Historial»
 * (por período, con búsqueda y filtros). El vendedor ve las ventas de su área; el administrador, todas.
 */
@Composable
fun SalesScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val sales = remember { SalesService(db, deviceCode) }
    val returns = remember { ReturnsService(db, deviceCode) }
    var historyTab by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    // El vendedor: solo su área. El administrador: todas o una
    val areas = remember { db.locationsQueries.selectByKind("SALES_AREA").executeAsList() }
    var areaFilter by rememberSaveable { mutableStateOf(if (session.isAdmin) null else session.location?.id) }

    // Las ventas del día se refrescan solas (llegan también de otros móviles al sincronizar)
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    LaunchedEffect(dataVersion) { version++ } // llegan cambios de otros equipos

    selected?.let { id ->
        PlatformBackHandler { selected = null }
        SaleDetail(id, sales, returns, session, notice, onBack = { selected = null; notice = null }) { msg, err -> notice = msg to err; version++ }
        return
    }

    VentasScaffold("Ventas realizadas", onBack) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(4.dp)) {
            Tab("Hoy", !historyTab, Modifier.weight(1f)) { historyTab = false }
            Tab("Historial", historyTab, Modifier.weight(1f)) { historyTab = true }
        }
        if (session.isAdmin && areas.size > 1) {
            ChoiceRow(null) {
                Choice("Todas las áreas", areaFilter == null, ColmadoColors.Blue) { areaFilter = null }
                areas.forEach { a -> Choice(a.name, areaFilter == a.id, ColmadoColors.Blue) { areaFilter = a.id } }
            }
        }
        notice?.let { Notice(it.first, it.second) }
        if (!historyTab) TodayTab(sales, returns, areaFilter, version) { notice = null; selected = it }
        else HistoryTab(sales, areaFilter, version) { notice = null; selected = it }
    }
}

@Composable
private fun TodayTab(sales: SalesService, returns: ReturnsService, areaId: String?, version: Int, onOpen: (String) -> Unit) {
    val now = nowMillis()
    val list = remember(version, areaId) { sales.sales(localDayStart(now), localDayStart(now, 1), areaId) }
    val todayReturns = remember(version, areaId) { returns.returns(localDayStart(now), localDayStart(now, 1), areaId).filter { it.doc.status == "CONFIRMED" } }
    val summary = sales.summary(list)
    SummaryCard("Vendido hoy", summary, big = true)
    if (todayReturns.isNotEmpty()) AdminCard {
        val refunded = todayReturns.sumOf { it.refundCents }
        LineRow("Devoluciones (${todayReturns.size})", "-" + refunded.money(), Danger)
        Row {
            Text("Neto del día", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text((summary.totalCents - refunded).money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
        }
    }
    val top = sales.topProducts(list)
    if (top.isNotEmpty()) AdminCard {
        SectionTitle("Más vendidos hoy")
        top.forEachIndexed { i, p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = ColmadoColors.Blue, fontWeight = FontWeight.Black, modifier = Modifier.width(24.dp))
                Text(p.name, color = ColmadoColors.NavyText, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Quantities.format(p.qtyMilli)} ${p.unit}", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
                Text(p.totalCents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
            }
        }
    }
    SectionTitle("Ventas de hoy (${list.size})")
    if (list.isEmpty()) Text("Todavía no hay ventas hoy.", color = Muted)
    list.forEach { SaleRow(it, showDate = false) { onOpen(it.doc.id) } }
}

@Composable
private fun HistoryTab(sales: SalesService, areaId: String?, version: Int, onOpen: (String) -> Unit) {
    var period by rememberSaveable { mutableStateOf(Period.Week) }
    var query by rememberSaveable { mutableStateOf("") }
    var seller by rememberSaveable { mutableStateOf<String?>(null) }
    var method by rememberSaveable { mutableStateOf<PaymentMethod?>(null) }
    val now = nowMillis()
    val (from, to) = when (period) {
        Period.Yesterday -> localDayStart(now, -1) to localDayStart(now)
        Period.Week -> localDayStart(now, -6) to localDayStart(now, 1)
        Period.Month -> localMonthStart(now) to localDayStart(now, 1)
        Period.LastMonth -> localMonthStart(now, -1) to localMonthStart(now)
    }
    val all = remember(version, areaId, period) { sales.sales(from, to, areaId) }
    val q = query.trim().lowercase()
    val shown = all.filter { s ->
        (seller == null || s.sellerId == seller) &&
            (method == null || method in s.methods) &&
            (q.isEmpty() || s.number.lowercase().contains(q) || s.lines.any { it.product_name.lowercase().contains(q) })
    }

    ChoiceRow(null) { Period.entries.forEach { p -> Choice(p.label, period == p, ColmadoColors.Blue) { period = p } } }
    Field("Buscar por comprobante o producto", query, { query = it })
    val sellers = all.map { it.sellerId to it.seller }.distinct()
    if (sellers.size > 1) ChoiceRow("Vendedor") {
        Choice("Todos", seller == null, ColmadoColors.Blue) { seller = null }
        sellers.forEach { (id, name) -> Choice(name, seller == id, ColmadoColors.Blue) { seller = id } }
    }
    ChoiceRow("Forma de pago") {
        Choice("Todas", method == null, ColmadoColors.Blue) { method = null }
        listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER, PaymentMethod.CARD).forEach { m ->
            Choice(PaymentLabels.of(m.name), method == m, ColmadoColors.Blue) { method = m }
        }
    }
    SummaryCard(period.label, sales.summary(shown), big = false)
    if (shown.isEmpty()) Text("No hay ventas con estos filtros.", color = Muted)
    // Agrupadas por día, con el total de cada día
    shown.groupBy { localDayStart(it.doc.created_at) }.forEach { (day, daySales) ->
        val dayTotal = daySales.filterNot { it.cancelled }.sumOf { it.doc.total_cents }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(dayLabel(day, now), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text("${plural(daySales.size, "venta", "ventas")} · ${dayTotal.money()}", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        daySales.forEach { SaleRow(it, showDate = false) { onOpen(it.doc.id) } }
    }
}

private fun dayLabel(day: Long, now: Long): String = when (day) {
    localDayStart(now) -> "Hoy"
    localDayStart(now, -1) -> "Ayer"
    else -> formatDateTime(day).substringBefore(' ')
}

@Composable
private fun SummaryCard(title: String, s: SalesSummary, big: Boolean) {
    AdminCard {
        Text(title, color = Muted, fontSize = 13.sp)
        Text(s.totalCents.money(), color = ColmadoColors.NavyText, fontSize = if (big) 30.sp else 24.sp, fontWeight = FontWeight.Black)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Stat("Ventas", s.count.toString())
            Stat("Ticket promedio", s.averageCents.money())
        }
        val methods = listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER, PaymentMethod.CARD, PaymentMethod.CREDIT, PaymentMethod.OTHER).filter { (s.byMethod[it] ?: 0) > 0 }
        if (methods.isNotEmpty()) Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            methods.forEach { m -> LineRow(PaymentLabels.of(m.name), s.byMethod.getValue(m).money()) }
        }
        if (s.discountCents > 0) LineRow("Descuentos", "-" + s.discountCents.money(), Danger)
        if (s.surchargeCents > 0) LineRow("Recargos por transferencia", "+" + s.surchargeCents.money(), Warning)
        if (s.cancelledCount > 0) LineRow("Anuladas (${s.cancelledCount})", s.cancelledCents.money(), Danger)
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, color = ColmadoColors.NavyText, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun LineRow(label: String, value: String, color: Color = ColmadoColors.NavyText) {
    Row {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SaleRow(s: SaleRecord, showDate: Boolean, onClick: () -> Unit) {
    val time = formatDateTime(s.doc.created_at).let { if (showDate) it else it.substringAfter(' ') }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(time, color = ColmadoColors.Blue, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(54.dp))
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.number, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                if (s.cancelled) Text("Anulada", color = Danger, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(50)).background(Danger.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 1.dp))
            }
            Text(
                "${s.seller} · ${plural(s.lines.size, "producto", "productos")} · " + s.methods.joinToString(" + ") { PaymentLabels.of(it.name) },
                color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            s.doc.total_cents.money(),
            color = if (s.cancelled) Muted else ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold,
            textDecoration = if (s.cancelled) TextDecoration.LineThrough else null,
        )
    }
}

// ---------------------------------------------------------------- Detalle

@Composable
private fun SaleDetail(
    id: String,
    sales: SalesService,
    returns: ReturnsService,
    session: Session,
    notice: Pair<String, Boolean>?,
    onBack: () -> Unit,
    onChanged: (String, Boolean) -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    val sale = remember(version) {
        sales.sale(id)
    } ?: return
    val business = LocalLicenseAccess.current.license?.business
    var printing by remember { mutableStateOf(false) }
    val share = rememberShareText("Compartir comprobante")
    var cancelling by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    val d = sale.doc

    VentasScaffold(sale.number, onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Venta", color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                val (text, color) = if (sale.cancelled) "Anulada" to Danger else "Cobrada" to Success
                Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp))
            }
            LineRow("Fecha", formatDateTime(d.created_at))
            LineRow("Atendió", sale.seller)
            LineRow("Área", sale.area)
            if (sale.cancelled) LineRow("Anulada", listOfNotNull(d.cancelled_at?.let(::formatDateTime), d.cancel_reason).joinToString(" · "), Danger)
        }
        AdminCard {
            SectionTitle("Productos (${sale.lines.size})")
            sale.lines.forEach { l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.product_name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Medium)
                        Text("${Quantities.format(l.qty_milli)} ${l.unit_abbr} × ${l.unit_price_cents.money()}", color = Muted, fontSize = 12.sp)
                    }
                    Text(l.total_cents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).background(Color(0xFFE3EAF5)).padding(top = 1.dp))
            LineRow("Subtotal", d.subtotal_cents.money())
            if (d.discount_cents > 0) LineRow("Descuento", "-" + d.discount_cents.money(), Danger)
            if (d.surcharge_cents > 0) LineRow("Recargo por transferencia", "+" + d.surcharge_cents.money(), Warning)
            Row {
                Text("Total", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                Text(d.total_cents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 20.sp)
            }
        }
        AdminCard {
            SectionTitle("Pago")
            sale.payments.forEach { p ->
                LineRow(PaymentLabels.of(p.method), p.amount_cents.money())
                if (p.method == "TRANSFER") {
                    LineRow("  Código", p.reference ?: "— (venta anterior)")
                    LineRow("  Teléfono", p.payer_phone ?: "—")
                }
                p.received_cents?.takeIf { it != p.amount_cents }?.let { LineRow("  Recibido", it.money()) }
                p.change_cents?.takeIf { it > 0 }?.let { LineRow("  Cambio", it.money(), Success) }
            }
        }
        // Devoluciones de esta venta
        val saleReturns = remember(version) { returns.returnsOf(id) }
        if (saleReturns.isNotEmpty()) AdminCard {
            SectionTitle("Devoluciones")
            saleReturns.forEach { r ->
                val rec = remember(r.id) { returns.record(r.id) }
                LineRow("${rec?.number ?: ""} · ${formatDateTime(r.created_at)}", "-" + r.total_cents.money(), Danger)
            }
        }
        ActionButton("Imprimir o enviar como imagen", Modifier.fillMaxWidth()) { printing = true }
        ActionButton("Compartir como texto", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
            share(sales.receiptText(sale, business, ::formatDateTime))
        }
        if (printing) com.example.colmado.ui.components.PrintReceiptDialog(com.example.colmado.data.Receipt.of(sale, business, ::formatDateTime)) { printing = false }
        // Anular: solo el administrador (devuelve las existencias al área)
        if (!sale.cancelled && session.isAdmin) {
            if (!cancelling) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextLink("Anular venta", Danger) { cancelling = true }
                }
            } else AdminCard {
                SectionTitle("Anular ${sale.number}", "Las existencias vuelven a ${sale.area}; la venta queda en el historial como anulada")
                Field("Motivo", reason, { reason = it.take(120) }, capitalize = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Volver", Modifier.weight(1f), color = Muted) { cancelling = false }
                    ActionButton("Anular", Modifier.weight(1f), color = Danger, enabled = reason.isNotBlank()) {
                        when (val r = sales.cancel(id, session.user.id, reason)) {
                            is OperationResult.Done -> onChanged("Venta ${r.number} anulada", false)
                            is OperationResult.Failed -> onChanged(r.message, true)
                        }
                        cancelling = false; version++
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Piezas

@Composable
internal fun VentasScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        ModuleTopBar(title, ColmadoColors.Blue, onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).fillMaxSize().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
internal fun Tab(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text, color = if (selected) Color.White else ColmadoColors.NavyText, fontWeight = FontWeight.Bold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.clip(RoundedCornerShape(11.dp)).background(if (selected) ColmadoColors.Blue else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 11.dp),
    )
}

private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
