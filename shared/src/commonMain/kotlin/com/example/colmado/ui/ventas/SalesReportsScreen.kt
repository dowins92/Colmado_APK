package com.example.colmado.ui.ventas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.PaymentLabels
import com.example.colmado.data.PaymentMethod
import com.example.colmado.data.Quantities
import com.example.colmado.data.ReturnsService
import com.example.colmado.data.SalesService
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.localMonthStart
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.almacen.Choice
import com.example.colmado.ui.almacen.ChoiceRow
import com.example.colmado.ui.almacen.Danger
import com.example.colmado.ui.almacen.Muted
import com.example.colmado.ui.almacen.Success
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money

private val reportPeriods = listOf("Hoy", "Ayer", "7 días", "Este mes", "Mes pasado")

/** Área de Venta → Reportes: ventas del período por forma de pago, vendedor, día y producto. */
@Composable
fun SalesReportsScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val sales = remember { SalesService(db, deviceCode) }
    val returns = remember { ReturnsService(db, deviceCode) }
    val areas = remember { db.locationsQueries.selectByKind("SALES_AREA").executeAsList() }
    var period by rememberSaveable { mutableIntStateOf(0) }
    var areaFilter by rememberSaveable { mutableStateOf(if (session.isAdmin) null else session.location?.id) }

    val dataVersion = com.example.colmado.data.rememberDataVersion()
    val now = remember { nowMillis() }
    val (from, to) = when (period) {
        0 -> localDayStart(now) to localDayStart(now, 1)
        1 -> localDayStart(now, -1) to localDayStart(now)
        2 -> localDayStart(now, -6) to localDayStart(now, 1)
        3 -> localMonthStart(now) to localMonthStart(now, 1)
        else -> localMonthStart(now, -1) to localMonthStart(now)
    }
    val list = remember(period, areaFilter, dataVersion) { sales.sales(from, to, areaFilter) }
    val summary = remember(list) { sales.summary(list) }
    val top = remember(list) { sales.topProducts(list, 10) }
    val refunds = remember(period, areaFilter, dataVersion) { returns.returns(from, to, areaFilter).filter { it.doc.status == "CONFIRMED" } }
    val abonos = remember(period, areaFilter, dataVersion) {
        db.customersQueries.paymentsBetween(from, to).executeAsList().filter { areaFilter == null || it.location_id == areaFilter }
    }
    val currency = remember(period, areaFilter, dataVersion) {
        areas.filter { areaFilter == null || it.id == areaFilter }
            .flatMap { a -> db.currencyPurchasesQueries.totalsAt(a.id, from, to).executeAsList() }
            .groupBy { it.currency_code }
            .map { (code, l) -> Triple(code, l.sumOf { it.amount_currency_cents ?: 0 }, l.sumOf { it.base_cents ?: 0 }) }
    }

    VentasScaffold("Reportes de ventas", onBack) {
        ChoiceRow(null) { reportPeriods.forEachIndexed { i, p -> Choice(p, period == i, ColmadoColors.Blue) { period = i } } }
        if (session.isAdmin && areas.size > 1) ChoiceRow(null) {
            Choice("Todas las áreas", areaFilter == null, ColmadoColors.Blue) { areaFilter = null }
            areas.forEach { a -> Choice(a.name, areaFilter == a.id, ColmadoColors.Blue) { areaFilter = a.id } }
        }
        val refundTotal = refunds.sumOf { it.refundCents }
        AdminCard {
            Text("Vendido", color = Muted, fontSize = 13.sp)
            Text(summary.totalCents.money(), color = ColmadoColors.NavyText, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Row(Modifier.padding(top = 6.dp)) {
                Stat2("Ventas", summary.count.toString(), Modifier.weight(1f))
                Stat2("Promedio", summary.averageCents.money(), Modifier.weight(1f))
                Stat2("Neto", (summary.totalCents - refundTotal).money(), Modifier.weight(1f))
            }
        }
        AdminCard {
            SectionTitle("Cómo pagaron")
            listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER, PaymentMethod.CARD, PaymentMethod.CREDIT, PaymentMethod.OTHER)
                .filter { (summary.byMethod[it] ?: 0) > 0 }
                .forEach { m -> Bar(PaymentLabels.of(m.name), summary.byMethod.getValue(m), summary.totalCents, if (m == PaymentMethod.CREDIT) Danger else ColmadoColors.Blue) }
            if (summary.count == 0) Text("Sin ventas en este período.", color = Muted)
            if (summary.discountCents > 0) Row2("Descuentos dados", "-" + summary.discountCents.money(), Danger)
            if (summary.surchargeCents > 0) Row2("Recargo por transferencia", summary.surchargeCents.money())
            if (refundTotal > 0) Row2("Devoluciones (${refunds.size})", "-" + refundTotal.money(), Danger)
            if (summary.cancelledCount > 0) Row2("Ventas anuladas (${summary.cancelledCount})", summary.cancelledCents.money(), Muted)
        }
        val credit = summary.byMethod[PaymentMethod.CREDIT] ?: 0
        val paid = abonos.sumOf { it.amount_cents }
        if (credit > 0 || paid > 0) AdminCard {
            SectionTitle("Fiado")
            Row2("Fiado en el período", credit.money(), Danger)
            Row2("Abonos cobrados (${abonos.size})", paid.money(), Success)
        }
        val bySeller = list.filterNot { it.cancelled }.groupBy { it.seller }
        if (bySeller.size > 0) AdminCard {
            SectionTitle("Por vendedor")
            bySeller.entries.sortedByDescending { e -> e.value.sumOf { it.doc.total_cents } }.forEach { (name, l) ->
                Bar("$name (${l.size})", l.sumOf { it.doc.total_cents }, summary.totalCents, ColmadoColors.Blue)
            }
        }
        if (areaFilter == null && areas.size > 1) {
            val byArea = list.filterNot { it.cancelled }.groupBy { it.area }
            if (byArea.isNotEmpty()) AdminCard {
                SectionTitle("Por área")
                byArea.entries.sortedByDescending { e -> e.value.sumOf { it.doc.total_cents } }.forEach { (name, l) ->
                    Bar(name, l.sumOf { it.doc.total_cents }, summary.totalCents, ColmadoColors.Orange)
                }
            }
        }
        if (period >= 2) {
            val byDay = list.filterNot { it.cancelled }.groupBy { localDayStart(it.doc.created_at) }
            if (byDay.isNotEmpty()) AdminCard {
                SectionTitle("Por día")
                val max = byDay.values.maxOf { l -> l.sumOf { it.doc.total_cents } }
                byDay.entries.sortedByDescending { it.key }.forEach { (day, l) ->
                    Bar(formatDateTime(day).substringBefore(' '), l.sumOf { it.doc.total_cents }, max, ColmadoColors.Blue)
                }
            }
        } else {
            val byHour = list.filterNot { it.cancelled }.groupBy { ((it.doc.created_at - localDayStart(it.doc.created_at)) / 3_600_000).toInt() }
            if (byHour.size > 1) AdminCard {
                SectionTitle("Por hora")
                val max = byHour.values.maxOf { l -> l.sumOf { it.doc.total_cents } }
                byHour.entries.sortedBy { it.key }.forEach { (h, l) ->
                    Bar("${h.toString().padStart(2, '0')}:00", l.sumOf { it.doc.total_cents }, max, ColmadoColors.Blue)
                }
            }
        }
        if (top.isNotEmpty()) AdminCard {
            SectionTitle("Más vendidos")
            top.forEachIndexed { i, p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.", color = Muted, modifier = Modifier.width(26.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${Quantities.format(p.qtyMilli)} ${p.unit}", color = Muted, fontSize = 12.sp)
                    }
                    Text(p.totalCents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (currency.isNotEmpty()) AdminCard {
            SectionTitle("Compra de divisas")
            currency.forEach { (code, amount, base) ->
                Row2("$code ${amount / 100}.${(amount % 100).toString().padStart(2, '0')}", "pagado ${base.money()}")
            }
        }
    }
}

@Composable
private fun Stat2(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun Row2(label: String, value: String, color: Color = ColmadoColors.NavyText) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Fila con una barra proporcional al máximo. */
@Composable
private fun Bar(label: String, value: Long, max: Long, color: Color) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row {
            Text(label, color = ColmadoColors.NavyText, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value.money(), color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color(0xFFE8EEF8))) {
            val f = if (max <= 0) 0f else (value.toFloat() / max).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth(f).height(6.dp).clip(RoundedCornerShape(50)).background(color))
        }
    }
}
