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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.KardexService
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductService
import com.example.colmado.data.Qty
import com.example.colmado.data.Quantities
import com.example.colmado.data.StockCountService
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

// ---------------------------------------------------------------- Conteo físico

/** Almacén → Conteo físico: abrir un conteo por ubicación, anotar lo contado y cerrar ajustando. */
@Composable
fun StockCountScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val counts = remember { StockCountService(db, deviceCode) }
    val ops = remember { OperationsService(db, deviceCode) }
    var selected by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var version by remember { mutableIntStateOf(0) }

    selected?.let { id ->
        PlatformBackHandler { selected = null; version++ }
        CountDetail(id, counts, ops, session, onBack = { selected = null; version++ }) { msg, err -> notice = msg to err; selected = null; version++ }
        return
    }

    val all = remember(version) { counts.list() }
    AlmacenScaffold("Conteo físico", onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            SectionTitle("Nuevo conteo", "Elige qué ubicación vas a contar. Puedes dejarlo a medias y seguir después.")
            ChoiceRow(null) {
                ops.locations().forEach { l ->
                    Choice(l.name, false) { notice = null; selected = counts.open(l.id, null, session.user.id); version++ }
                }
            }
        }
        if (all.isEmpty()) Text("Aún no hay conteos.", color = Muted)
        all.forEach { c ->
            val s = remember(c.id, c.updated_at, version) { counts.summary(c.id) }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { notice = null; selected = c.id }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(ops.locationName(c.location_id), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text("${formatDateTime(c.created_at)} · contados ${s.counted} de ${s.total}", color = Muted, fontSize = 12.sp)
                }
                val (label, color) = when (c.status) { "OPEN" -> "En curso" to Warning; "CLOSED" -> "Cerrado" to Success; else -> "Cancelado" to Danger }
                Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp))
            }
        }
    }
}

@Composable
private fun CountDetail(
    id: String, counts: StockCountService, ops: OperationsService, session: Session,
    onBack: () -> Unit, onClosed: (String, Boolean) -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    val count = remember(version) { counts.byId(id) } ?: return
    val lines = remember(version) { counts.lines(id) }
    val summary = remember(version) { counts.summary(id) }
    val texts = remember { mutableStateMapOf<String, String>() }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) } // 0 todos, 1 sin contar, 2 con diferencia
    var confirmClose by remember { mutableStateOf(false) }
    val open = count.status == "OPEN"

    AlmacenScaffold("Conteo · ${ops.locationName(count.location_id)}", onBack) {
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Contados ${summary.counted} de ${summary.total}", color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Abierto ${formatDateTime(count.created_at)}", color = Muted, fontSize = 12.sp)
                }
                if (!open) count.document_id?.let { doc -> ops.document(doc)?.let { Text(ops.number(it), color = ColmadoColors.Blue, fontWeight = FontWeight.Bold) } }
            }
            InfoLine("Diferencias", summary.differences.toString())
            if (summary.shortageCents > 0) InfoLine("Faltante (al costo)", "-" + summary.shortageCents.money())
            if (summary.surplusCents > 0) InfoLine("Sobrante (al costo)", "+" + summary.surplusCents.money())
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Buscar producto o código", query, { query = it }, Modifier.weight(1f))
            ScanButton { query = it }
        }
        ChoiceRow(null) {
            listOf("Todos", "Sin contar", "Con diferencia").forEachIndexed { i, label -> Choice(label, filter == i) { filter = i } }
        }
        val q = query.trim().lowercase()
        lines.filter { l ->
            (q.isEmpty() || l.product_name.lowercase().contains(q) || (l.barcode ?: "").contains(q)) &&
                when (filter) { 1 -> l.counted_milli == null; 2 -> l.counted_milli != null && l.counted_milli != l.system_milli; else -> true }
        }.forEach { l ->
            val delta = l.counted_milli?.let { it - l.system_milli }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.product_name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Sistema: ${Quantities.format(l.system_milli)} ${l.unit_abbr}", color = Muted, fontSize = 12.sp)
                    }
                    delta?.let {
                        val (t, c) = when { it == 0L -> "Cuadra" to Success; it < 0 -> "Faltan ${Quantities.format(-it)}" to Danger; else -> "Sobran ${Quantities.format(it)}" to Warning }
                        Text(t, color = c, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                if (open) Field(
                    "Contado (${l.unit_abbr})", texts[l.id] ?: l.counted_milli?.let { Quantities.format(it) } ?: "",
                    { t ->
                        val clean = t.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9)
                        texts[l.id] = clean
                        val v = if (clean.isBlank()) null else Quantities.parse(clean, l.unit_decimals == 1L)
                        if (clean.isBlank() || v != null) { counts.setCounted(l.id, v); version++ }
                    },
                    keyboard = KeyboardType.Decimal,
                ) else Text("Contado: ${l.counted_milli?.let { Quantities.format(it) } ?: "—"}", color = ColmadoColors.NavyText, fontSize = 14.sp)
            }
        }
        if (open) {
            ActionButton("Cerrar y ajustar existencias", Modifier.fillMaxWidth(), color = Success, enabled = summary.counted > 0) { confirmClose = true }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextLink("Cancelar conteo", Danger) { counts.cancel(id, session.user.id); onClosed("Conteo cancelado", false) }
            }
        }
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        containerColor = Color.White,
        title = { Text("¿Cerrar el conteo?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Text(
                "Las existencias de los ${summary.counted} productos contados pasarán a ser lo contado " +
                    "(${summary.differences} diferencias). Los productos sin contar no se tocan.",
                color = ColmadoColors.NavyText,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirmClose = false
                counts.close(id, session.user.id).fold(
                    { n -> onClosed(if (n != null) "Conteo cerrado: ajuste $n" else "Conteo cerrado sin diferencias", false) },
                    { onClosed(it.message ?: "No se pudo cerrar", true) },
                )
            }) { Text("Cerrar y ajustar") }
        },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Seguir contando") } },
    )
}

// ---------------------------------------------------------------- Auditoría (kardex)

/** Almacén → Auditoría: historial de movimientos de un producto en una ubicación (kardex). */
@Composable
fun KardexScreen(db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val ops = remember { OperationsService(db, deviceCode) }
    val kardex = remember { KardexService(db, deviceCode) }
    val products = remember { ProductService(db, deviceCode).all() }
    val locations = remember { ops.locations() }
    var locationId by remember { mutableStateOf(locations.firstOrNull()?.id) }
    var productId by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    AlmacenScaffold("Auditoría de movimientos", onBack) {
        ChoiceRow("Ubicación") { locations.forEach { l -> Choice(l.name, locationId == l.id) { locationId = l.id } } }
        val product = products.firstOrNull { it.id == productId }
        if (product == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Buscar producto o código", query, { query = it }, Modifier.weight(1f))
                ScanButton { code -> products.firstOrNull { it.barcode == code }?.let { productId = it.id } ?: run { query = code } }
            }
            val q = query.trim().lowercase()
            products.filter { q.isEmpty() || it.name.lowercase().contains(q) || (it.barcode ?: "").contains(q) }.take(40).forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { productId = p.id }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProductThumb(p.image_path, p.category_name, size = 36.dp)
                    Text(p.name, color = ColmadoColors.NavyText, modifier = Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    locationId?.let { Text("${Quantities.format(ops.stockOf(p.id, it))} ${p.unit_abbr}", color = Muted, fontSize = 13.sp) }
                }
            }
        } else {
            val entries = remember(productId, locationId) { locationId?.let { kardex.entries(product.id, it) } ?: emptyList() }
            AdminCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProductThumb(product.image_path, product.category_name)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(product.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
                        locationId?.let { Text("Existencia: ${Quantities.format(ops.stockOf(product.id, it))} ${product.unit_abbr}", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold) }
                    }
                    TextLink("Cambiar") { productId = null }
                }
            }
            if (entries.isEmpty()) Text("Sin movimientos en esta ubicación.", color = Muted)
            entries.forEach { e ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(e.document, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold,
                            textDecoration = if (e.cancelled) TextDecoration.LineThrough else null)
                        Text("${e.type.label} · ${e.user}", color = Muted, fontSize = 12.sp)
                        Text(formatDateTime(e.at), color = Muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(96.dp)) {
                        Text((if (e.deltaMilli > 0) "+" else "") + Quantities.format(e.deltaMilli), color = if (e.deltaMilli > 0) Success else Danger, fontWeight = FontWeight.ExtraBold)
                        Text("queda ${Quantities.format(e.balanceMilli)}", color = Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
