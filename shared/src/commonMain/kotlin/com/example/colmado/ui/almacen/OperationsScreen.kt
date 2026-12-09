package com.example.colmado.ui.almacen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.example.colmado.data.DocumentType
import com.example.colmado.data.OperationKind
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductArtKey
import com.example.colmado.data.ProductInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.Qty
import com.example.colmado.data.Quantities
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Document
import com.example.colmado.db.ProductsFull
import com.example.colmado.platform.formatDateTime
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.theme.ColmadoColors

private sealed interface OpMode {
    data object List : OpMode
    data object New : OpMode
    data class Detail(val id: String) : OpMode
}

/** Almacén → Entradas / Salidas / Transferencias: documentos recientes, nuevo documento y detalle. */
@Composable
fun OperationsScreen(kind: OperationKind, session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val ops = remember { OperationsService(db, deviceCode) }
    var mode by remember { mutableStateOf<OpMode>(OpMode.List) }
    var version by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    when (val m = mode) {
        OpMode.New -> {
            PlatformBackHandler { mode = OpMode.List }
            OperationEditor(kind, ops, session, db, deviceCode,
                onCancel = { mode = OpMode.List },
                onPosted = { id, msg -> notice = msg to false; version++; mode = OpMode.Detail(id) },
            )
        }
        is OpMode.Detail -> {
            PlatformBackHandler { mode = OpMode.List; notice = null }
            DocumentDetail(m.id, ops, session, notice, onBack = { mode = OpMode.List; notice = null }, onChanged = { msg, err -> notice = msg to err; version++ })
        }
        OpMode.List -> AlmacenScaffold(kind.title, onBack) {
            val docs = remember(version) { ops.documents(kind) }
            val pending = remember(version) { if (kind == OperationKind.Transferencias) ops.pendingTransfers() else emptyList() }
            notice?.let { Notice(it.first, it.second) }
            ActionButton("+ Nueva ${kind.singular.lowercase()}", Modifier.fillMaxWidth()) { notice = null; mode = OpMode.New }
            // Desagregar cajas que ya están en un área (o en el almacén)
            if (kind == OperationKind.Salidas) {
                var unbundling by remember { mutableStateOf(false) }
                ActionButton("Desagregar cajas", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) { notice = null; unbundling = true }
                if (unbundling) UnbundleDialog(session, db, deviceCode, ops, onDismiss = { unbundling = false }) { msg -> notice = msg to false; unbundling = false; version++ }
            }
            if (pending.isNotEmpty()) {
                AdminCard {
                    SectionTitle("Pendientes de recibir", "Mueven las existencias al confirmar la recepción en destino")
                    pending.forEach { d -> DocumentRow(d, ops) { notice = null; mode = OpMode.Detail(d.id) } }
                }
            }
            SectionTitle("Recientes")
            if (docs.isEmpty()) Text("Aún no hay ${kind.title.lowercase()}.", color = Muted)
            docs.filter { it.status != "DRAFT" }.forEach { d -> DocumentRow(d, ops) { notice = null; mode = OpMode.Detail(d.id) } }
        }
    }
}

@Composable
private fun DocumentRow(d: Document, ops: OperationsService, onClick: () -> Unit) {
    val type = DocumentType.valueOf(d.type)
    val lines = remember(d.id, d.updated_at) { ops.lines(d.id) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ops.number(d), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
                StatusChip(d.status, Modifier.padding(start = 8.dp))
            }
            Text("${type.label} · ${route(d, ops)}", color = ColmadoColors.NavyText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${formatDateTime(d.created_at)} · ${lines.size} ${if (lines.size == 1) "producto" else "productos"}", color = Muted, fontSize = 12.sp)
        }
        if (d.total_cents > 0) Text(d.total_cents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.ExtraBold)
    }
}

private fun route(d: Document, ops: OperationsService): String = when {
    d.type == DocumentType.UNBUNDLE.name -> "Desagregación en ${ops.locationName(d.location_to_id)}"
    d.location_from_id != null && d.location_to_id != null -> "${ops.locationName(d.location_from_id)} → ${ops.locationName(d.location_to_id)}"
    d.location_to_id != null -> "a ${ops.locationName(d.location_to_id)}" + (ops.partyName(d.party_id)?.let { " · $it" } ?: "")
    else -> "de ${ops.locationName(d.location_from_id)}" + (ops.partyName(d.party_id)?.let { " · $it" } ?: "")
}

@Composable
internal fun StatusChip(status: String, modifier: Modifier = Modifier) {
    val (text, color) = when (status) {
        "DRAFT" -> "Pendiente" to Warning
        "CANCELLED" -> "Anulado" to Danger
        else -> "Confirmado" to Success
    }
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp))
}

// ---------------------------------------------------------------- Nuevo documento

private class EditLine(val product: ProductsFull) {
    var qty by mutableStateOf("")
    // Salida de una caja desagregable: llega al destino ya desagregada en sueltos
    var unbundle by mutableStateOf(false)
    var cost by mutableStateOf(if (product.cost_cents > 0) product.cost_cents.centsText() else "")
    // Vencimiento del lote (dd/mm/aaaa), opcional en las entradas
    var expires by mutableStateOf("")
}

@Composable
private fun OperationEditor(
    kind: OperationKind,
    ops: OperationsService,
    session: Session,
    db: ColmadoDatabase,
    deviceCode: String,
    onCancel: () -> Unit,
    onPosted: (documentId: String, message: String) -> Unit,
) {
    val locations = remember { ops.locations() }
    val central = locations.firstOrNull { it.kind == "CENTRAL" }?.id
    val firstArea = locations.firstOrNull { it.kind == "SALES_AREA" }?.id
    var type by remember { mutableStateOf(kind.types.first()) }
    var from by remember { mutableStateOf(central) }
    var to by remember { mutableStateOf(if (kind == OperationKind.Entradas) central else firstArea) }
    var partyId by remember { mutableStateOf<String?>(null) }
    var reasonId by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf<EditLine>() }
    var picking by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var newBarcode by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var suppliersVersion by remember { mutableIntStateOf(0) }
    var newSupplier by remember { mutableStateOf("") }
    // Entradas en divisas (v13): moneda de los costos y tasa de esta compra
    val currencyService = remember { com.example.colmado.data.CurrencyService(db, deviceCode) }
    val baseCurrency = remember { currencyService.base() }
    val foreignCurrencies = remember { currencyService.active().filter { it.is_base == 0L && currencyService.currentRate(it.code) != null } }
    var currencyCode by remember { mutableStateOf<String?>(null) }
    var rateText by remember { mutableStateOf("") }
    val rateMicro = currencyCode?.let { com.example.colmado.data.Rates.parse(rateText)?.takeIf { r -> r > 0 } }

    val isEntry = kind == OperationKind.Entradas
    val needsFrom = type.direction != DocumentType.Direction.IN
    val needsTo = type.direction == DocumentType.Direction.IN || type.direction == DocumentType.Direction.MOVE
    // La salida a un área de venta sale de un almacén (no de otra área)
    val fromChoices = if (type == DocumentType.ISSUE) locations.filter { it.kind != "SALES_AREA" } else locations
    if (needsFrom && from != null && fromChoices.none { it.id == from }) from = fromChoices.firstOrNull()?.id
    // Salidas: a un área de venta o a un área de elaboración (materias primas, o el elaborado hacia la venta)
    val toChoices = if (type == DocumentType.ISSUE) locations.filter { it.kind == "SALES_AREA" || it.kind == "PRODUCTION" } else locations
    if (type == DocumentType.ISSUE && to != null && toChoices.none { it.id == to }) to = toChoices.firstOrNull()?.id

    AlmacenScaffold("Nueva ${kind.singular.lowercase()}", onBack = onCancel) {
        AdminCard {
            if (kind.types.size > 1) {
                ChoiceRow("Tipo") { kind.types.forEach { t -> Choice(t.label, type == t) { type = t; error = null } } }
            }
            if (needsFrom) ChoiceRow(if (isEntry) "Ubicación" else "Sale de") {
                fromChoices.forEach { l -> Choice(l.name, from == l.id) { from = l.id; error = null } }
            }
            if (needsTo) ChoiceRow(if (isEntry) "Entra en" else "Hacia") {
                toChoices.forEach { l -> Choice(l.name, to == l.id) { to = l.id; error = null } }
            }
            if (type == DocumentType.PURCHASE || type == DocumentType.SUPPLIER_RETURN) {
                val suppliers = remember(suppliersVersion) { ops.suppliers() }
                ChoiceRow("Proveedor") {
                    Choice("Sin indicar", partyId == null) { partyId = null }
                    suppliers.forEach { s -> Choice(s.name, partyId == s.id) { partyId = s.id } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Field("Nuevo proveedor", newSupplier, { newSupplier = it.take(40) }, Modifier.weight(1f), capitalize = true)
                    ActionButton("Añadir", Modifier.width(96.dp), color = ColmadoColors.Blue, enabled = newSupplier.isNotBlank()) {
                        ops.addSupplier(newSupplier, null, session.user.id).fold(
                            { partyId = it; newSupplier = ""; suppliersVersion++ }, { error = it.message },
                        )
                    }
                }
            }
            // Compra pagada en otra moneda: los costos se escriben en esa moneda y se pasan a moneda base con la tasa
            if (isEntry && foreignCurrencies.isNotEmpty()) {
                ChoiceRow("Moneda de los costos") {
                    Choice(baseCurrency?.code ?: "Moneda base", currencyCode == null) {
                        if (currencyCode != null) lines.forEach { l -> l.cost = if (l.product.cost_cents > 0) l.product.cost_cents.centsText() else "" }
                        currencyCode = null; error = null
                    }
                    foreignCurrencies.forEach { c ->
                        Choice(c.code, currencyCode == c.code) {
                            val rate = currencyService.currentRate(c.code)!!
                            currencyCode = c.code; rateText = com.example.colmado.data.Rates.format(rate); error = null
                            // Costos de partida convertidos a la moneda elegida
                            lines.forEach { l -> l.cost = if (l.product.cost_cents > 0) com.example.colmado.data.Rates.fromBase(l.product.cost_cents, rate).centsText() else "" }
                        }
                    }
                }
                if (currencyCode != null) {
                    Field("Tasa de esta compra: 1 $currencyCode = … ${baseCurrency?.code ?: ""}", rateText, { rateText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12); error = null }, keyboard = KeyboardType.Decimal)
                    Text("Viene la tasa vigente; cámbiala si pagaste a otra. Los costos se guardan en ${baseCurrency?.code ?: "moneda base"} con esta tasa y la entrada recuerda la moneda y la tasa.", color = Muted, fontSize = 12.sp)
                }
            }
            if (type == DocumentType.SHRINKAGE) {
                val reasons = remember { ops.warehouse.activeReasons().filter { it.direction != "IN" } }
                ChoiceRow("Motivo") { reasons.forEach { r -> Choice(r.name, reasonId == r.id) { reasonId = r.id; error = null } } }
            }
        }

        AdminCard {
            SectionTitle("Productos", if (lines.isEmpty()) "Añade lo que ${if (isEntry) "entra" else "sale"}" else "${lines.size} productos")
            val unbundler = remember { com.example.colmado.data.UnbundleService(db, deviceCode) }
            lines.forEach { l ->
                LineEditor(l, isEntry, if (needsFrom) from else null, ops, currencyCode, rateMicro) { lines.remove(l) }
                // Salida a un área: las cajas desagregables se pueden enviar en cajas o desagregadas
                if (type == DocumentType.ISSUE) remember(l.product.id) { unbundler.infoOf(l.product.id) }?.let { info ->
                    Row(Modifier.padding(start = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Enviar:", color = Muted, fontSize = 13.sp)
                        Choice("En ${info.boxUnit}", !l.unbundle) { l.unbundle = false }
                        Choice("Desagregado (${Quantities.format(info.unitsMilli)} ${info.looseUnit} c/u)", l.unbundle) { l.unbundle = true }
                    }
                    if (l.unbundle) Quantities.parse(l.qty)?.let { q ->
                        Text("Llegarán ${Quantities.format(q * info.unitsMilli / Qty.ONE)} ${info.looseUnit} de «${info.looseName}»", color = ColmadoColors.Blue, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            ActionButton("+ Añadir producto", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) { picking = true; error = null }
            if (isEntry && lines.isNotEmpty()) {
                val total = lines.sumOf { l -> (Quantities.parse(l.qty) ?: 0) * (parseCents(l.cost) ?: 0) / Qty.ONE }
                Row {
                    Text("Total", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    if (currencyCode == null) Text(total.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    else Column(horizontalAlignment = Alignment.End) {
                        Text("${total.centsText()} $currencyCode", color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        rateMicro?.let { Text("= ${com.example.colmado.data.Rates.toBase(total, it).money()}", color = Muted, fontSize = 13.sp) }
                    }
                }
            }
        }
        AdminCard {
            Field("Notas (opcional)", notes, { notes = it.take(200) })
            Notice(error, true)
            ActionButton("Confirmar ${kind.singular.lowercase()}", Modifier.fillMaxWidth(), enabled = lines.isNotEmpty()) {
                val parsed = lines.map { l ->
                    val qty = Quantities.parse(l.qty, decimals = l.product.unit_decimals == 1L)
                        ?: return@ActionButton run { error = "Revisa la cantidad de «${l.product.name}»" + if (l.product.unit_decimals == 0L) " (solo enteros)" else "" }
                    val typed = if (isEntry) (if (l.cost.isBlank()) 0L else parseCents(l.cost) ?: return@ActionButton run { error = "Revisa el costo de «${l.product.name}»" }) else 0L
                    val expires = if (!isEntry || l.expires.isBlank()) null
                        else com.example.colmado.data.IsoDates.fromDayMonthYear(l.expires) ?: return@ActionButton run { error = "Revisa la fecha de vencimiento de «${l.product.name}» (dd/mm/aaaa)" }
                    if (currencyCode != null && isEntry) {
                        val rate = rateMicro ?: return@ActionButton run { error = "Revisa la tasa de $currencyCode" }
                        OperationLine(l.product.id, qty, com.example.colmado.data.Rates.toBase(typed, rate), expires, foreignCostCents = typed)
                    } else OperationLine(l.product.id, qty, typed, expires)
                }
                val unbundled = if (type == DocumentType.ISSUE) lines.filter { it.unbundle }.map { it.product.id }.toSet() else emptySet()
                when (val r = if (unbundled.isNotEmpty() && from != null && to != null)
                    com.example.colmado.data.UnbundleService(db, deviceCode).issue(from!!, to!!, parsed, unbundled, session.user.id, notes)
                else ops.post(
                    type, session.user.id, parsed, if (needsFrom) from else null, if (needsTo) to else null, partyId, reasonId, notes,
                    currencyCode = if (isEntry) currencyCode else null, rateMicro = if (isEntry) rateMicro else null,
                )) {
                    is OperationResult.Done -> {
                        // Tras una compra más cara, avisa de los productos que se quedaron por debajo del margen mínimo
                        val low = if (isEntry) com.example.colmado.data.AlertsService(db, deviceCode).lowMargins().filter { m -> parsed.any { it.productId == m.productId } } else emptyList()
                        val base = if (r.pending) "${kind.singular} ${r.number} enviada: pendiente de recibir" else "${kind.singular} ${r.number} registrada"
                        onPosted(r.documentId, base + when (low.size) {
                            0 -> ""
                            1 -> ". «${low[0].name}» quedó por debajo del margen mínimo: precio sugerido ${low[0].suggestedCents.money()} (ver Alertas)"
                            else -> ". ${low.size} productos quedaron por debajo del margen mínimo (ver Alertas)"
                        })
                    }
                    is OperationResult.Failed -> error = r.message
                }
            }
        }
    }

    if (picking) ProductPicker(
        ops = ops, db = db, deviceCode = deviceCode, origin = if (needsFrom) from else null,
        allowCreate = isEntry,
        onPick = { p -> if (lines.none { it.product.id == p.id }) lines.add(EditLine(p)); picking = false },
        onCreate = { code -> picking = false; newBarcode = code; creating = true },
        onDismiss = { picking = false },
    )
    if (creating) QuickProductDialog(
        session = session, db = db, deviceCode = deviceCode, barcode = newBarcode,
        onCreated = { p -> lines.add(EditLine(p)); creating = false },
        onDismiss = { creating = false },
    )
}

@Composable
private fun LineEditor(l: EditLine, isEntry: Boolean, origin: String?, ops: OperationsService, currencyCode: String? = null, rateMicro: Long? = null, onRemove: () -> Unit) {
    val available = origin?.let { remember(it, l.product.id) { ops.stockOf(l.product.id, it) } }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProductThumb(l.product.image_path, l.product.category_name, size = 38.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(l.product.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                available?.let { Text("Hay ${Quantities.format(it)} ${l.product.unit_abbr}", color = if (it <= 0) Danger else Muted, fontSize = 12.sp) }
            }
            Text("✕", color = Danger, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onRemove).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Cantidad (${l.product.unit_abbr})", l.qty, { l.qty = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9) },
                Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            if (isEntry) Field(if (currencyCode != null) "Costo unitario ($currencyCode)" else "Costo unitario", l.cost, { l.cost = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) },
                Modifier.weight(1f), keyboard = KeyboardType.Decimal)
        }
        if (isEntry && currencyCode != null && rateMicro != null) parseCents(l.cost)?.let { c ->
            Text("= ${com.example.colmado.data.Rates.toBase(c, rateMicro).money()} por ${l.product.unit_abbr}", color = Muted, fontSize = 12.sp)
        }
        if (isEntry) Field("Vence (dd/mm/aaaa, opcional)", l.expires, { t ->
            // Solo cifras: las barras se ponen solas (31122026 → 31/12/2026)
            val d = t.filter(Char::isDigit).take(8)
            l.expires = buildString { d.forEachIndexed { i, c -> if (i == 2 || i == 4) append('/'); append(c) } }
        }, keyboard = KeyboardType.Number)
    }
}

/** Elegir un producto (con sus existencias en el origen); en las entradas, también crear uno nuevo. */
@Composable
internal fun ProductPicker(
    ops: OperationsService,
    db: ColmadoDatabase,
    deviceCode: String,
    origin: String?,
    allowCreate: Boolean,
    onPick: (ProductsFull) -> Unit,
    onCreate: (barcode: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    // Con origen (salidas y transferencias) solo se puede elegir lo que hay allí; en las entradas, todo
    val products = remember(origin) {
        ProductService(db, deviceCode).all().filter { it.active == 1L && (origin == null || ops.stockOf(it.id, origin) > 0) }
    }
    var query by remember { mutableStateOf("") }
    var unknownCode by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Elegir producto", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Buscar por nombre o código", query, { query = it; unknownCode = null }, Modifier.weight(1f))
                    // Con la cámara: si el código es de un producto se elige; si no, se ofrece crearlo con ese código
                    ScanButton { code ->
                        products.firstOrNull { it.barcode == code }?.let(onPick) ?: run { query = code; unknownCode = code }
                    }
                }
                unknownCode?.let { code ->
                    Text("Ningún producto tiene el código $code.", color = Danger, fontSize = 13.sp)
                    if (allowCreate) TextLink("+ Crear producto con el código $code", ColmadoColors.Orange) { onCreate(code) }
                }
                if (allowCreate && unknownCode == null) TextLink("+ Producto nuevo", ColmadoColors.Orange) { onCreate(null) }
                val q = query.trim().lowercase()
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val shown = products.filter { q.isEmpty() || it.name.lowercase().contains(q) || (it.barcode ?: "").contains(q) }
                    if (shown.isEmpty()) Text(if (products.isEmpty()) (if (origin != null) "No hay existencias en el origen. Registra antes una entrada." else "No hay productos todavía.") else "Ningún producto coincide.", color = Muted)
                    shown.forEach { p ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).clickable { onPick(p) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProductThumb(p.image_path, p.category_name, size = 36.dp)
                            Text(p.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            origin?.let { val s = ops.stockOf(p.id, it); Text("${Quantities.format(s)} ${p.unit_abbr}", color = if (s <= 0) Danger else Muted, fontSize = 12.sp) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/** Alta rápida de un producto al recibir mercancía (lo demás se completa en Productos). */
@Composable
private fun QuickProductDialog(session: Session, db: ColmadoDatabase, deviceCode: String, barcode: String?, onCreated: (ProductsFull) -> Unit, onDismiss: () -> Unit) {
    val products = remember { ProductService(db, deviceCode) }
    val warehouse = remember { com.example.colmado.data.WarehouseSettings(db, deviceCode) }
    val units = remember { warehouse.units() }
    val categories = remember { warehouse.categories() }
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var unitId by remember { mutableStateOf(units.firstOrNull { it.name == "Unidad" }?.id ?: units.first().id) }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Producto nuevo", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                barcode?.let { Text("Código de barras: $it", color = Muted, fontSize = 13.sp) }
                Field("Nombre", name, { name = it.take(60); error = null }, capitalize = true)
                Field("Precio de venta", price, { price = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(12) }, keyboard = KeyboardType.Decimal)
                ChoiceRow("Unidad") { units.forEach { u -> Choice(u.abbreviation, unitId == u.id) { unitId = u.id } } }
                ChoiceRow("Categoría") { categories.forEach { c -> Choice(c.name, categoryId == c.id) { categoryId = if (categoryId == c.id) null else c.id } } }
                Notice(error, true)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && parseCents(price) != null, onClick = {
                val input = ProductInput(name, categoryId, unitId, barcode, 0, parseCents(price)!!, warehouse.defaultMinStockMilli(), false, null)
                products.create(input, session.user.id).fold(
                    { id -> products.all().firstOrNull { it.id == id }?.let(onCreated) },
                    { error = it.message },
                )
            }) { Text("Crear y añadir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ---------------------------------------------------------------- Detalle

@Composable
private fun DocumentDetail(
    id: String,
    ops: OperationsService,
    session: Session,
    notice: Pair<String, Boolean>?,
    onBack: () -> Unit,
    onChanged: (String, Boolean) -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    val doc = remember(version) { ops.document(id) } ?: return
    val lines = remember(version) { ops.lines(id) }
    val type = DocumentType.valueOf(doc.type)
    val isEntry = type in OperationKind.Entradas.types
    var cancelling by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }

    AlmacenScaffold(ops.number(doc), onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(type.label, color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                StatusChip(doc.status)
            }
            DetailRow("Fecha", formatDateTime(doc.created_at))
            DetailRow("Registró", ops.userName(doc.user_id))
            doc.location_from_id?.let { DetailRow("Sale de", ops.locationName(it)) }
            doc.location_to_id?.let { DetailRow(if (isEntry) "Entra en" else if (type == DocumentType.UNBUNDLE) "En" else "Hacia", ops.locationName(it)) }
            ops.partyName(doc.party_id)?.let { DetailRow("Proveedor", it) }
            if (doc.currency_code != null && doc.exchange_rate_micro != null) DetailRow("Moneda", "${doc.currency_code} · tasa 1 ${doc.currency_code} = ${com.example.colmado.data.Rates.format(doc.exchange_rate_micro)}")
            ops.reasonName(doc.reason_id)?.let { DetailRow("Motivo", it) }
            doc.notes?.let { DetailRow("Notas", it) }
            if (doc.status == "CANCELLED") DetailRow("Anulado", listOfNotNull(doc.cancelled_at?.let(::formatDateTime), doc.cancel_reason).joinToString(" · "))
        }
        AdminCard {
            SectionTitle("Productos (${lines.size})")
            lines.forEach { l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.product_name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Medium)
                        if (isEntry) Text("${l.unit_price_cents.money()} c/u" + (l.foreign_cost_cents?.let { f -> " (${f.centsText()} ${doc.currency_code ?: ""})" } ?: ""), color = Muted, fontSize = 12.sp)
                    }
                    Text("${Quantities.format(l.qty_milli)} ${l.unit_abbr}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    if (isEntry) Text(l.total_cents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                }
            }
            if (isEntry) Row {
                Text("Total", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(doc.total_cents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
        }
        if (doc.status == "DRAFT") {
            ActionButton("Confirmar recepción en ${ops.locationName(doc.location_to_id)}", Modifier.fillMaxWidth(), color = Success) {
                when (val r = ops.confirmReception(id, session.user.id)) {
                    is OperationResult.Done -> onChanged("Recepción de ${r.number} confirmada: las existencias ya se movieron", false)
                    is OperationResult.Failed -> onChanged(r.message, true)
                }
                version++
            }
        }
        if (doc.status != "CANCELLED") {
            if (!cancelling) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextLink(if (doc.status == "DRAFT") "Descartar transferencia" else "Anular documento", Danger) { cancelling = true }
                }
            } else AdminCard {
                SectionTitle("Anular ${ops.number(doc)}", if (doc.status == "DRAFT") "No se movió nada todavía" else "Se crean los movimientos inversos; el historial no se borra")
                Field("Motivo", reason, { reason = it.take(120) }, capitalize = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Volver", Modifier.weight(1f), color = Muted) { cancelling = false }
                    ActionButton("Anular", Modifier.weight(1f), color = Danger, enabled = reason.isNotBlank()) {
                        when (val r = ops.cancel(id, session.user.id, reason)) {
                            is OperationResult.Done -> onChanged("${r.number} anulado", false)
                            is OperationResult.Failed -> onChanged(r.message, true)
                        }
                        cancelling = false; version++
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.width(96.dp))
        Text(value, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Desagregar cajas que ya están en una ubicación (DES-…): baja de cajas y alta de sueltos. */
@Composable
private fun UnbundleDialog(session: Session, db: ColmadoDatabase, deviceCode: String, ops: OperationsService, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val service = remember { com.example.colmado.data.UnbundleService(db, deviceCode) }
    val locations = remember { ops.locations() }
    val boxes = remember { service.boxes() }
    var locationId by remember { mutableStateOf(locations.firstOrNull { it.kind == "SALES_AREA" }?.id ?: locations.firstOrNull()?.id) }
    var boxId by remember { mutableStateOf(boxes.firstOrNull()?.boxId) }
    var count by remember { mutableStateOf("1") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color.White,
        title = { Text("Desagregar cajas", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (boxes.isEmpty()) { Text("Ningún producto se desagrega todavía. Actívalo en la ficha del producto (Productos › «Se puede desagregar»).", color = Muted); return@Column }
                ChoiceRow("¿Dónde?") { locations.forEach { l -> Choice(l.name, l.id == locationId) { locationId = l.id; error = null } } }
                ChoiceRow("Producto") {
                    boxes.forEach { b ->
                        val stock = locationId?.let { ops.stockOf(b.boxId, it) } ?: 0
                        Choice("${b.boxName} (hay ${Quantities.format(stock)})", b.boxId == boxId) { boxId = b.boxId; error = null }
                    }
                }
                Field("Cuántas cajas", count, { count = it.filter(Char::isDigit).take(4); error = null }, keyboard = KeyboardType.Number)
                boxes.firstOrNull { it.boxId == boxId }?.let { b ->
                    val n = count.toLongOrNull() ?: 0
                    Text("Salen $n ${b.boxUnit} y entran ${Quantities.format(n * b.unitsMilli)} ${b.looseUnit} de «${b.looseName}»", color = ColmadoColors.Blue, fontSize = 13.sp)
                }
                Notice(error, true)
            }
        },
        confirmButton = {
            TextButton(enabled = boxes.isNotEmpty() && (count.toLongOrNull() ?: 0) > 0, onClick = {
                val loc = locationId ?: return@TextButton
                val box = boxId ?: return@TextButton
                when (val r = service.unbundle(loc, box, (count.toLongOrNull() ?: 0) * Qty.ONE, session.user.id)) {
                    is OperationResult.Done -> onDone("Desagregación ${r.number} registrada")
                    is OperationResult.Failed -> error = r.message
                }
            }) { Text("Desagregar", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
