package com.example.colmado.ui.ventas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.PaymentMethod
import com.example.colmado.data.ProductHistory
import com.example.colmado.data.ProductHistoryService
import com.example.colmado.data.Quantities
import com.example.colmado.data.SaleRecord
import com.example.colmado.data.ShiftGoodsService
import com.example.colmado.data.ShiftProducts
import com.example.colmado.data.nowMillis
import com.example.colmado.db.Cash_session
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.localMonthStart
import com.example.colmado.platform.todayIso
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.almacen.Choice
import com.example.colmado.ui.almacen.ChoiceRow
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money

private val Muted = Color(0xFF6B7A99)
private val Danger = Color(0xFFD93025)
private val Success = Color(0xFF1FA34A)
private val Warning = Color(0xFFE08A00)
private val Line = Color(0xFFE3EAF5)
private val Stripe = Color(0xFFF4F7FC)

private val datePeriods = listOf("Hoy", "Ayer", "7 días", "Este mes", "Mes pasado", "Otras fechas")

/**
 * Área de Venta → Historial de un producto: todo lo que pasó con un producto en el área, en un turno de
 * caja (de la apertura al cierre) o entre fechas. Para aclarar un faltante o un sobrante: lo que había,
 * lo que llegó, cada venta (con su vendedor, precio y forma de pago), las devoluciones y el resto de salidas.
 * Es del área del vendedor (el administrador sin área asignada ve la primera área de venta).
 */
@Composable
fun ProductHistoryScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ProductHistoryService(db, deviceCode) }
    val areaId = remember {
        session.location?.id ?: db.locationsQueries.selectByKind("SALES_AREA").executeAsList().firstOrNull()?.id
    }
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    val products = remember(areaId, dataVersion) { areaId?.let { service.productsOfArea(it) } ?: emptyList() }
    val shifts = remember(areaId, dataVersion) { areaId?.let { ShiftGoodsService(db, deviceCode).sessions(it, 60) } ?: emptyList() }

    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var byShift by rememberSaveable { mutableStateOf(true) }
    var shiftId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAllShifts by rememberSaveable { mutableStateOf(false) }
    var period by rememberSaveable { mutableIntStateOf(0) }
    var fromText by rememberSaveable { mutableStateOf("") }
    var toText by rememberSaveable { mutableStateOf("") }

    VentasScaffold("Historial de un producto", onBack) {
        if (areaId == null) { Text("No tienes un área de venta asignada.", color = Muted); return@VentasScaffold }
        val chosen = products.firstOrNull { it.first == productId }

        // 1. El producto
        AdminCard {
            SectionTitle("Producto", if (chosen == null) "Busca el producto que quieres revisar" else null)
            if (chosen != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(chosen.second, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text("Cambiar", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { productId = null }.padding(8.dp))
                }
            } else {
                Field("Buscar producto", query, { query = it })
                val q = query.trim().lowercase()
                val found = products.filter { q.isEmpty() || it.second.lowercase().contains(q) }.take(if (q.isEmpty()) 12 else 30)
                if (found.isEmpty()) Text(if (products.isEmpty()) "Aún no hay movimientos en el área." else "No hay productos con «$query».", color = Muted, fontSize = 14.sp)
                found.forEach { (id, name) ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                    Text(name, color = ColmadoColors.NavyText, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable { productId = id; query = "" }.padding(vertical = 11.dp))
                }
            }
        }
        if (chosen == null) return@VentasScaffold

        // 2. El turno o las fechas
        AdminCard {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Stripe).padding(4.dp)) {
                Tab("Por turno", byShift, Modifier.weight(1f)) { byShift = true }
                Tab("Por fechas", !byShift, Modifier.weight(1f)) { byShift = false }
            }
            if (byShift) {
                if (shifts.isEmpty()) Text("Todavía no hay turnos en el área.", color = Muted, fontSize = 14.sp)
                val shown = if (showAllShifts) shifts else shifts.take(6)
                shown.forEach { s ->
                    val on = s.id == (shiftId ?: shifts.firstOrNull()?.id)
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (on) ColmadoColors.Blue else Stripe)
                            .clickable { shiftId = s.id }.padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(shiftRange(s), color = if (on) Color.White else ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(if (s.closed_at == null) "Turno actual (caja abierta)" else "Turno cerrado", color = if (on) Color.White.copy(alpha = 0.8f) else Muted, fontSize = 12.sp)
                    }
                }
                if (shifts.size > 6) Text(
                    if (showAllShifts) "Ver menos" else "Ver todos los turnos (${shifts.size})", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showAllShifts = !showAllShifts }.padding(6.dp),
                )
            } else {
                ChoiceRow(null) { datePeriods.forEachIndexed { i, p -> Choice(p, period == i, ColmadoColors.Blue) { period = i } } }
                if (period == datePeriods.lastIndex) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field("Desde (dd/mm/aaaa)", fromText, { fromText = it.filter { c -> c.isDigit() || c == '/' }.take(10) }, Modifier.weight(1f))
                        Field("Hasta (dd/mm/aaaa)", toText, { toText = it.filter { c -> c.isDigit() || c == '/' }.take(10) }, Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. El historial
        // La hora de «ahora» se renueva cuando llegan cambios (ventas de otros equipos)
        val now = remember(dataVersion) { nowMillis() }
        val range: Pair<Long, Long>? = if (byShift) {
            shifts.firstOrNull { it.id == (shiftId ?: shifts.firstOrNull()?.id) }?.let { it.opened_at to ((it.closed_at ?: now) + 1) }
        } else when (period) {
            0 -> localDayStart(now) to localDayStart(now, 1)
            1 -> localDayStart(now, -1) to localDayStart(now)
            2 -> localDayStart(now, -6) to localDayStart(now, 1)
            3 -> localMonthStart(now) to localMonthStart(now, 1)
            4 -> localMonthStart(now, -1) to localMonthStart(now)
            else -> {
                val f = dayStartOf(fromText, now)
                val t = dayStartOf(toText, now)
                if (f != null && t != null && t >= f) f to localDayStart(t, 1) else null
            }
        }
        if (range == null) {
            if (!byShift && period == datePeriods.lastIndex) Text("Escribe las dos fechas (por ejemplo 01/12/2026 y 15/12/2026).", color = Muted, fontSize = 13.sp)
            return@VentasScaffold
        }
        val history = remember(productId, range, dataVersion) { service.of(chosen.first, areaId, range.first, range.second) }
        if (history == null) { Text("No se encontró el producto.", color = Muted); return@VentasScaffold }
        ProductHistoryBody(history)
    }
}

/** El resumen del producto y todos sus movimientos (en el historial y en el cierre de caja). */
@Composable
internal fun ProductHistoryBody(h: ProductHistory) {
    val u = h.unit
    AdminCard {
        SectionTitle(h.name, "${formatDateTime(h.from)} → ${formatDateTime(minOf(h.to - 1, nowMillis()))}")
        LinesTable(buildList {
            add(Triple("Había al empezar", qty(h.openingMilli, u), ColmadoColors.NavyText))
            add(Triple("+ Llegó al área", if (h.entriesMilli > 0) "+" + qty(h.entriesMilli, u) else "—", if (h.entriesMilli > 0) Success else Muted))
            add(Triple("− Vendido (${h.salesCount} ${if (h.salesCount == 1) "venta" else "ventas"})", if (h.soldMilli != 0L) "−" + qty(h.soldMilli, u) else "—", if (h.soldMilli != 0L) ColmadoColors.Blue else Muted))
            if (h.returnedMilli != 0L) add(Triple("+ Devuelto por clientes", "+" + qty(h.returnedMilli, u), Warning))
            if (h.otherMilli != 0L) add(Triple(if (h.otherMilli < 0) "− Mermas, ajustes y otras salidas" else "+ Ajustes y otras entradas",
                (if (h.otherMilli > 0) "+" else "−") + qty(kotlin.math.abs(h.otherMilli), u), if (h.otherMilli < 0) Danger else Success))
            add(Triple("Quedó", qty(h.finalMilli, u), ColmadoColors.NavyText))
        })
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Importe vendido", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(h.salesCents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        }
    }
    AdminCard {
        SectionTitle("Movimientos (${h.moves.size})", if (h.moves.isEmpty()) "No hubo movimientos en este período" else "En el orden en que ocurrieron")
        if (h.moves.isNotEmpty()) {
            val scroll = rememberScrollState()
            Column(Modifier.horizontalScroll(scroll)) {
                Row(Modifier.background(Stripe).padding(vertical = 6.dp)) {
                    Head("Fecha y hora", 118.dp, TextAlign.Start); Head("Documento", 150.dp, TextAlign.Start); Head("Quién", 96.dp, TextAlign.Start)
                    Head("Cantidad", 86.dp); Head("Precio", 82.dp); Head("Importe", 92.dp); Head("Pago", 130.dp, TextAlign.Start)
                }
                h.moves.forEachIndexed { i, m ->
                    Box(Modifier.width(754.dp).height(1.dp).background(Line))
                    val strike = if (m.cancelled && m.isSale) TextDecoration.LineThrough else null
                    Row(Modifier.background(if (i % 2 == 1) Stripe else Color.White).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cell(formatDateTime(m.at), 118.dp, Muted, TextAlign.Start)
                        Column(Modifier.width(150.dp).padding(horizontal = 6.dp)) {
                            Text(m.number, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 13.sp, textDecoration = strike)
                            Text(m.label + if (m.cancelled && m.isSale && m.deltaMilli < 0) " (anulada)" else "", color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Cell(m.user, 96.dp, ColmadoColors.NavyText, TextAlign.Start)
                        Cell((if (m.deltaMilli > 0) "+" else "−") + qty(kotlin.math.abs(m.deltaMilli), h.unit), 86.dp, if (m.deltaMilli > 0) Success else if (m.isSale) ColmadoColors.Blue else Danger, bold = true)
                        Cell(m.unitPriceCents?.takeIf { m.isSale || m.isReturn }?.money() ?: "", 82.dp, Muted)
                        Cell(if (m.amountCents != 0L) m.amountCents.money() else "", 92.dp, ColmadoColors.NavyText, bold = true)
                        Cell(m.methods.joinToString(" + "), 130.dp, Muted, TextAlign.Start)
                    }
                }
            }
        }
    }
}

/**
 * Cierre de caja → pestaña «Productos vendidos»: lo vendido en el turno, producto a producto y por precio,
 * con buscador y filtros por vendedor y forma de pago. Al tocar un producto se ve su historial del turno.
 */
@Composable
internal fun ShiftSoldProductsTab(shift: Cash_session, sales: List<SaleRecord>, db: ColmadoDatabase, deviceCode: String) {
    var query by rememberSaveable(shift.id) { mutableStateOf("") }
    var seller by rememberSaveable(shift.id) { mutableStateOf<String?>(null) }
    var method by rememberSaveable(shift.id) { mutableStateOf<String?>(null) }
    var open by rememberSaveable(shift.id) { mutableStateOf<String?>(null) }
    val sellers = remember(sales) { sales.filterNot { it.cancelled }.map { it.sellerId to it.seller }.distinct() }
    val methods = remember(sales) { sales.filterNot { it.cancelled }.flatMap { it.methods }.distinct() }
    val rows = remember(sales, seller, method) { ShiftProducts.of(sales, seller, method?.let { PaymentMethod.valueOf(it) }) }
    val q = query.trim().lowercase()
    val shown = rows.filter { q.isEmpty() || it.name.lowercase().contains(q) }

    open?.let { productId ->
        val service = remember { ProductHistoryService(db, deviceCode) }
        val h = remember(productId, shift.id) { service.of(productId, shift.location_id, shift.opened_at, (shift.closed_at ?: nowMillis()) + 1) }
        Text("‹ Volver a los productos vendidos", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { open = null }.padding(6.dp))
        if (h != null) ProductHistoryBody(h)
        return
    }

    AdminCard {
        Field("Buscar producto", query, { query = it })
        if (sellers.size > 1) ChoiceRow("Vendedor") {
            Choice("Todos", seller == null, ColmadoColors.Blue) { seller = null }
            sellers.forEach { (id, name) -> Choice(name, seller == id, ColmadoColors.Blue) { seller = id } }
        }
        if (methods.size > 1) ChoiceRow("Forma de pago") {
            Choice("Todas", method == null, ColmadoColors.Blue) { method = null }
            methods.forEach { m -> Choice(com.example.colmado.data.PaymentLabels.of(m.name), method == m.name, ColmadoColors.Blue) { method = m.name } }
        }
        if (method != null && sales.any { s -> s.methods.size > 1 }) Text("Las ventas con pago mixto cuentan en las dos formas de pago.", color = Muted, fontSize = 12.sp)
    }
    AdminCard {
        val units = shown.groupBy { it.unit }.map { (unit, l) -> qty(l.sumOf { it.qtyMilli }, unit) }
        SectionTitle("Productos vendidos (${shown.map { it.productId }.distinct().size})", if (shown.isEmpty()) "No hay ventas con estos filtros" else "Toca un producto para ver su historial del turno")
        if (shown.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(Stripe).padding(vertical = 6.dp)) {
                Text("Producto", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
                Head("Cantidad", 82.dp); Head("Precio", 78.dp); Head("Importe", 90.dp)
            }
            shown.forEachIndexed { i, r ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                Row(
                    Modifier.fillMaxWidth().background(if (i % 2 == 1) Stripe else Color.White).clickable { open = r.productId }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(r.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${r.sales} ${if (r.sales == 1) "venta" else "ventas"}", color = Muted, fontSize = 11.sp)
                    }
                    Cell(qty(r.qtyMilli, r.unit), 82.dp, ColmadoColors.NavyText, bold = true)
                    Cell(r.priceCents.money(), 78.dp, Muted)
                    Cell(r.amountCents.money(), 90.dp, ColmadoColors.NavyText, bold = true)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Row(Modifier.fillMaxWidth().background(Stripe).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Total", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
                Text(shown.sumOf { it.amountCents }.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
            if (seller == null && method == null && q.isEmpty()) {
                val discounts = sales.filterNot { it.cancelled }.sumOf { it.doc.discount_cents }
                val surcharges = sales.filterNot { it.cancelled }.sumOf { it.doc.surcharge_cents }
                if (discounts != 0L || surcharges != 0L) Text(
                    buildString {
                        append("Además: ")
                        if (discounts != 0L) append("descuentos −${discounts.money()}")
                        if (discounts != 0L && surcharges != 0L) append(" · ")
                        if (surcharges != 0L) append("recargos por transferencia +${surcharges.money()}")
                        append(" (ya están en el «Total vendido» del arqueo).")
                    },
                    color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (units.isNotEmpty()) Text("Cantidades: " + units.joinToString(" · "), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun LinesTable(rows: List<Triple<String, String, Color>>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White)) {
        rows.forEachIndexed { i, (label, value, color) ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Row(Modifier.fillMaxWidth().background(if (i % 2 == 1) Stripe else Color.White).padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text(label, color = ColmadoColors.NavyText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Head(text: String, w: androidx.compose.ui.unit.Dp, align: TextAlign = TextAlign.End) =
    Text(text, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = align, modifier = Modifier.width(w).padding(horizontal = 6.dp))

@Composable
private fun Cell(text: String, w: androidx.compose.ui.unit.Dp, color: Color, align: TextAlign = TextAlign.End, bold: Boolean = false) =
    Text(text, color = color, fontSize = 13.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = align,
        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(w).padding(horizontal = 6.dp))

private fun qty(milli: Long, unit: String) = "${Quantities.format(milli)} $unit".trim()

private fun shiftRange(s: Cash_session) = "${formatDateTime(s.opened_at)} → " + (s.closed_at?.let { formatDateTime(it) } ?: "abierto")

/** «15/12/2026» → inicio de ese día (hora local); null si no es una fecha válida. */
private fun dayStartOf(text: String, now: Long): Long? {
    val p = text.trim().split('/')
    if (p.size != 3) return null
    val d = p[0].toIntOrNull() ?: return null
    val m = p[1].toIntOrNull() ?: return null
    val y = p[2].toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: return null
    if (m !in 1..12 || d !in 1..31) return null
    val today = todayIso().split('-').map { it.toInt() }
    val diff = daysFromCivil(y, m, d) - daysFromCivil(today[0], today[1], today[2])
    return localDayStart(now, diff.toInt())
}

/** Días desde 1970-01-01 de una fecha del calendario (algoritmo de Howard Hinnant). */
private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val mp = (month + 9) % 12
    val doy = (153 * mp + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146097 + doe - 719468
}
