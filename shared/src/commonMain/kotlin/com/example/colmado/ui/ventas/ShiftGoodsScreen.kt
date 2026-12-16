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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.GoodsReception
import com.example.colmado.data.Quantities
import com.example.colmado.data.ShiftGoods
import com.example.colmado.data.ShiftGoodsService
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.rememberShareText
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.almacen.Muted
import com.example.colmado.ui.almacen.Success
import com.example.colmado.ui.almacen.Warning
import com.example.colmado.ui.theme.ColmadoColors

private val Line = Color(0xFFE3EAF5)
private val ExitRed = Color(0xFFD93025)

/**
 * Área de Venta → Mercancía recibida: lo que había en el área al abrir la caja y todo lo que el
 * área fue recibiendo durante el turno (salidas del almacén, transferencias, entradas directas),
 * con el resumen por producto. El vendedor ve su área; la administradora, la que elija.
 */
@Composable
fun ShiftGoodsScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ShiftGoodsService(db, deviceCode) }
    val areas = remember {
        db.locationsQueries.selectByKind("SALES_AREA").executeAsList().filter { session.isAdmin || it.id == session.location?.id }
    }
    var areaId by rememberSaveable { mutableStateOf(session.location?.id ?: areas.firstOrNull()?.id) }
    // Llega mercancía desde el almacén (otro equipo): se actualiza sola
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    val sessions = remember(areaId, dataVersion) { areaId?.let { service.sessions(it) } ?: emptyList() }
    var sessionId by rememberSaveable(areaId) { mutableStateOf<String?>(null) }
    val shownId = sessionId ?: sessions.firstOrNull()?.id
    val goods = remember(shownId, dataVersion) { shownId?.let { service.of(it) } }
    val share = rememberShareText("Enviar la mercancía del turno")

    VentasScaffold("Mercancía recibida", onBack) {
        if (areas.isEmpty()) { Text("No tienes un área de venta asignada.", color = Muted); return@VentasScaffold }
        if (areas.size > 1) Chips(areas.map { it.id to it.name }, areaId) { areaId = it }
        if (sessions.size > 1) Chips(
            sessions.take(10).mapIndexed { i, s -> s.id to if (s.closed_at == null) "Turno actual" else if (i == 0) "Último turno" else formatDateTime(s.opened_at).substringBefore(' ') },
            shownId,
        ) { sessionId = it }

        if (goods == null) {
            AdminCard {
                SectionTitle("Aún no hay turnos", "El turno empieza al abrir la caja en el Mostrador. Desde ese momento verás aquí la existencia inicial y todo lo que te llegue.")
            }
            return@VentasScaffold
        }
        Header(goods) { share(goodsText(goods)) }
        if (!goods.open && sessions.firstOrNull()?.id == goods.session.id) {
            Text("La caja está cerrada: este es el último turno. Al abrirla empieza uno nuevo.", color = Muted, fontSize = 13.sp)
        }
        if (goods.pending.isNotEmpty()) AdminCard {
            SectionTitle("Por recibir (${goods.pending.size})", "Transferencias enviadas a tu área que aún no se han confirmado")
            goods.pending.forEach { Reception(it, pending = true) }
        }
        // Resumen por producto
        AdminCard {
            SectionTitle("Resumen por producto", "Lo que había al abrir + lo que llegó − lo que salió del área sin venderse (mermas, ajustes…)")
            if (goods.products.isEmpty()) Text("No hay mercancía en el área.", color = Muted, fontSize = 14.sp)
            else {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)) {
                    Head("Producto", Modifier.weight(1f), TextAlign.Start)
                    Head("Inicial", Modifier.width(64.dp)); Head("Recibido", Modifier.width(70.dp)); Head("Salidas", Modifier.width(64.dp)); Head("Total", Modifier.width(64.dp))
                }
                goods.products.forEach { p ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, color = ColmadoColors.NavyText, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Num(qty(p.openingMilli, p.unit), Modifier.width(64.dp), Muted)
                        Num(if (p.receivedMilli > 0) "+" + qty(p.receivedMilli, p.unit) else "—", Modifier.width(70.dp), if (p.receivedMilli > 0) Success else Muted, bold = p.receivedMilli > 0)
                        Num(if (p.exitedMilli > 0) "−" + qty(p.exitedMilli, p.unit) else "—", Modifier.width(64.dp), if (p.exitedMilli > 0) ExitRed else Muted, bold = p.exitedMilli > 0)
                        Num(qty(p.totalMilli, p.unit), Modifier.width(64.dp), ColmadoColors.NavyText, bold = true)
                    }
                }
            }
        }
        // Lo que fue llegando, en orden
        AdminCard {
            SectionTitle("Recibido en el turno (${goods.receptions.size})", if (goods.receptions.isEmpty()) "Todavía no ha llegado mercancía nueva" else "En el orden en que llegó")
            goods.receptions.forEach { Reception(it, pending = false) }
        }
        // Lo que salió del área sin venderse
        if (goods.exits.isNotEmpty()) AdminCard {
            SectionTitle("Salidas del área en el turno (${goods.exits.size})", "Mermas, consumo, ajustes, envíos a otra ubicación… (no son ventas)")
            goods.exits.forEach { Reception(it, pending = false, exit = true) }
        }
        // Lo que había al abrir la caja
        AdminCard {
            SectionTitle("Existencia inicial", "Lo que había en ${goods.area} al abrir la caja (${formatDateTime(goods.session.opened_at)})")
            if (goods.opening.isEmpty()) Text("El área estaba vacía al abrir.", color = Muted, fontSize = 14.sp)
            goods.opening.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(l.name, color = ColmadoColors.NavyText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(qty(l.qtyMilli, l.unit), color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Header(g: ShiftGoods, onShare: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.area, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                Text(
                    "Abrió ${g.openedBy} · ${formatDateTime(g.session.opened_at)}" + (g.session.closed_at?.let { " · cerró ${formatDateTime(it)}" } ?: ""),
                    color = Muted, fontSize = 12.sp,
                )
            }
            Text(
                if (g.open) "Turno abierto" else "Turno cerrado", color = if (g.open) Success else Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background((if (g.open) Success else Muted).copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Productos al abrir", g.opening.size.toString(), ColmadoColors.Blue, Modifier.weight(1f))
            Stat("Entregas recibidas", g.receptions.size.toString(), Success, Modifier.weight(1f))
            Stat("Por recibir", g.pending.size.toString(), if (g.pending.isEmpty()) Muted else Warning, Modifier.weight(1f))
        }
        Row { Box(Modifier.weight(1f)); TextLink("Compartir", onClick = onShare) }
    }
}

@Composable
private fun Reception(r: GoodsReception, pending: Boolean, exit: Boolean = false) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${r.kind} · ${r.number}", color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text((if (exit) (r.from.takeIf { it.isNotBlank() }?.let { "$it · " } ?: "") else "Desde ${r.from} · ") + "${formatDateTime(r.at)} · por ${r.by}", color = Muted, fontSize = 12.sp)
            }
            if (pending) Text("Pendiente", color = Warning, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        r.lines.forEach { l ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(l.name, color = ColmadoColors.NavyText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text((if (exit) "−" else if (pending) "" else "+") + qty(l.qtyMilli, l.unit), color = if (exit) ExitRed else if (pending) Warning else Success, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.08f)).padding(10.dp)) {
        Text(value, color = color, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Chips(items: List<Pair<String, String>>, selected: String?, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (id, label) ->
            val on = id == selected
            Text(
                label, color = if (on) Color.White else ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) ColmadoColors.Blue else Color.White).clickable { onPick(id) }.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Head(text: String, modifier: Modifier, align: TextAlign = TextAlign.End) =
    Text(text.uppercase(), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = align, modifier = modifier)

@Composable
private fun Num(text: String, modifier: Modifier, color: Color, bold: Boolean = false) =
    Text(text, color = color, fontSize = 14.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.End, modifier = modifier)

private fun qty(milli: Long, unit: String) = Quantities.format(milli) + if (unit.isNotBlank()) " $unit" else ""

/** Texto para compartir por WhatsApp/Telegram. */
private fun goodsText(g: ShiftGoods): String = buildString {
    appendLine("Mercancía del turno · ${g.area}")
    appendLine("Abrió ${g.openedBy}: ${formatDateTime(g.session.opened_at)}")
    g.session.closed_at?.let { appendLine("Cerró: ${formatDateTime(it)}") }
    appendLine()
    appendLine("Producto: inicial + recibido − salidas = total")
    g.products.forEach { p ->
        appendLine("${p.name}: ${qty(p.openingMilli, p.unit)} + ${qty(p.receivedMilli, p.unit)} − ${qty(p.exitedMilli, p.unit)} = ${qty(p.totalMilli, p.unit)}")
    }
    if (g.exits.isNotEmpty()) {
        appendLine()
        appendLine("Salidas del área:")
        g.exits.forEach { r ->
            appendLine("${formatDateTime(r.at)} · ${r.kind} ${r.number}" + (r.from.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""))
            r.lines.forEach { appendLine("  ${it.name}: −${qty(it.qtyMilli, it.unit)}") }
        }
    }
    if (g.receptions.isNotEmpty()) {
        appendLine()
        appendLine("Recibido:")
        g.receptions.forEach { r ->
            appendLine("${formatDateTime(r.at)} · ${r.number} desde ${r.from}")
            r.lines.forEach { appendLine("  ${it.name}: +${qty(it.qtyMilli, it.unit)}") }
        }
    }
    if (g.pending.isNotEmpty()) {
        appendLine()
        appendLine("Por recibir: " + g.pending.joinToString(", ") { it.number })
    }
}
