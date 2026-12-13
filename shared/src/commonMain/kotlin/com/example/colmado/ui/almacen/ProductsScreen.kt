package com.example.colmado.ui.almacen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.ProductArtKey
import com.example.colmado.data.ProductInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.Quantities
import com.example.colmado.data.SampleData
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.ProductsFull
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.components.ProductArt
import com.example.colmado.ui.components.ProductShape
import com.example.colmado.ui.theme.ColmadoColors

/** Almacén → Productos: catálogo con alta, edición y desactivación. */
@Composable
fun ProductsScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val products = remember { ProductService(db, deviceCode) }
    var version by remember { mutableIntStateOf(0) }
    val all = remember(version) { products.all() }
    val stock = remember(version) { all.associate { it.id to products.totalStock(it.id) } }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) } // "new" o id del producto
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var market by remember { mutableStateOf(false) }
    // Importar desde Excel: lo leído del archivo, para revisarlo antes de crear los productos
    var importing by remember { mutableStateOf<List<com.example.colmado.data.ImportItem>?>(null) }
    val pickExcel = com.example.colmado.platform.rememberXlsxPicker { entries ->
        if (entries == null) return@rememberXlsxPicker
        runCatching { com.example.colmado.data.XlsxReader.firstSheet(entries) }
            .mapCatching { com.example.colmado.data.ProductImport.parse(it).getOrThrow() }
            .fold(
                { rows -> importing = com.example.colmado.data.ProductImport.preview(db, deviceCode, rows) },
                { notice = (it.message ?: "No se pudo leer el Excel") to true },
            )
    }
    // Dos pestañas: lo que hay en existencia (en cualquier ubicación) y lo que no
    var withStockTab by remember { mutableStateOf(true) }

    importing?.let { items ->
        PlatformBackHandler { importing = null }
        ExcelImportScreen(session, db, deviceCode, items, onDone = { msg -> importing = null; notice = msg?.let { it to false }; version++ })
        return
    }
    if (market) {
        PlatformBackHandler { market = false }
        MarketCatalogScreen(session, db, deviceCode, onDone = { msg -> market = false; notice = msg?.let { it to false }; version++ })
        return
    }
    editing?.let { target ->
        PlatformBackHandler { editing = null }
        ProductEditor(
            session = session, db = db, deviceCode = deviceCode,
            product = all.firstOrNull { it.id == target },
            onDone = { msg -> editing = null; notice = msg?.let { it to false }; version++ },
        )
        return
    }

    AlmacenScaffold("Productos", onBack) {
        notice?.let { Notice(it.first, it.second) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Buscar por nombre o código", query, { query = it }, Modifier.weight(1f))
            ScanButton { code -> all.firstOrNull { it.barcode == code }?.let { notice = null; editing = it.id } ?: run { query = code } }
            ActionButton("+ Nuevo", Modifier.width(110.dp)) { notice = null; editing = "new" }
        }
        // De un solo uso: una vez cargados, el botón desaparece (también en los demás equipos)
        val marketLoaded = remember(version) { com.example.colmado.data.CubanMarket.alreadyLoaded(db) }
        if (!marketLoaded) ActionButton("Cargar productos del mercado cubano", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) { notice = null; market = true }
        ActionButton("Importar productos desde Excel", Modifier.fillMaxWidth(), color = Success) { notice = null; pickExcel() }
        val withoutPrice = all.count { it.active == 1L && it.price_cents <= 0 }
        if (withoutPrice > 0) Text("$withoutPrice productos sin precio: no se pueden vender hasta que les pongas uno.", color = Danger, fontSize = 13.sp)
        if (all.isEmpty()) {
            AdminCard {
                SectionTitle("Aún no hay productos", "Crea el primero, carga los del mercado cubano o los ${SampleData.count} productos de ejemplo para probar Colmado. Solo se crean en Productos: las existencias llegan con las entradas al almacén.")
                ActionButton("Cargar productos de ejemplo", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
                    val r = SampleData.load(db, deviceCode, session.user.id, withStock = false)
                    notice = (r.getOrNull() ?: r.exceptionOrNull()?.message ?: "Error") to r.isFailure
                    version++
                }
            }
        }
        val q = query.trim().lowercase()
        val inStock = all.filter { (stock[it.id] ?: 0) > 0 }
        val noStock = all.filter { (stock[it.id] ?: 0) <= 0 }
        if (all.isNotEmpty()) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(true to "En existencia (${inStock.size})", false to "Sin existencia (${noStock.size})").forEach { (tab, label) ->
                val on = withStockTab == tab
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) ColmadoColors.Blue else Color.Transparent)
                        .clickable { withStockTab = tab }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = if (on) Color.White else ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            }
        }
        val tabList = if (withStockTab) inStock else noStock
        val shown = tabList.filter { q.isEmpty() || it.name.lowercase().contains(q) || (it.barcode ?: "").contains(q) }
        if (all.isNotEmpty()) Text("${shown.size} de ${tabList.size} productos", color = Muted, fontSize = 13.sp)
        if (all.isNotEmpty() && tabList.isEmpty()) Text(
            if (withStockTab) "Ningún producto tiene existencias todavía. Llegan con las entradas al almacén." else "Todos los productos tienen existencias.",
            color = Muted, fontSize = 14.sp,
        )
        shown.forEach { p -> ProductRow(p, stock[p.id] ?: 0) { notice = null; editing = p.id } }
    }
}

@Composable
private fun ProductRow(p: ProductsFull, stock: Long, onClick: () -> Unit) {
    val inactive = p.active == 0L
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProductThumb(p.image_path, p.category_name)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.name, color = if (inactive) Muted else ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(p.category_name ?: "Sin categoría", p.barcode, if (inactive) "Desactivado" else null).joinToString(" · "),
                color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            if (p.price_cents > 0) Text(p.price_cents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.ExtraBold)
            else Text("Sin precio", color = Danger, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("${Quantities.format(stock)} ${p.unit_abbr}", color = if (stock <= 0) Danger else Muted, fontSize = 12.sp)
        }
    }
}

/** Alta o edición de un producto. */
@Composable
private fun ProductEditor(session: Session, db: ColmadoDatabase, deviceCode: String, product: ProductsFull?, onDone: (String?) -> Unit) {
    val products = remember { ProductService(db, deviceCode) }
    val warehouse = remember { WarehouseSettings(db, deviceCode) }
    val units = remember { warehouse.units() }
    val categories = remember { warehouse.categories() }
    val art0 = ProductArtKey.decode(product?.image_path)

    var name by remember { mutableStateOf(product?.name ?: "") }
    var categoryId by remember { mutableStateOf(product?.category_id) }
    var unitId by remember { mutableStateOf(product?.unit_id ?: units.firstOrNull { it.name == "Unidad" }?.id ?: units.first().id) }
    var price by remember { mutableStateOf(product?.price_cents?.centsText() ?: "") }
    var cost by remember { mutableStateOf(product?.cost_cents?.centsText() ?: "") }
    var barcode by remember { mutableStateOf(product?.barcode ?: "") }
    var minStock by remember { mutableStateOf(Quantities.format(product?.min_stock_milli ?: warehouse.defaultMinStockMilli())) }
    var favorite by remember { mutableStateOf(product?.favorite == 1L) }
    var shape by remember { mutableStateOf(art0?.first ?: "Bag") }
    var color by remember { mutableStateOf(art0?.second ?: "43A047") }
    var error by remember { mutableStateOf<String?>(null) }

    val priceCents = parseCents(price)
    val costCents = if (cost.isBlank()) 0L else parseCents(cost)
    val minMilli = Quantities.parse(minStock)

    AlmacenScaffold(product?.name ?: "Nuevo producto", onBack = { onDone(null) }) {
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF000000 or color.toLong(16)).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    ProductArt(ProductShape.valueOf(shape), Color(0xFF000000 or color.toLong(16)), Modifier.size(50.dp))
                }
                Text("Así se verá en el Mostrador", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
            }
            Field("Nombre", name, { name = it.take(60); error = null }, capitalize = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Precio de venta", price, { price = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(12); error = null }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                Field("Costo", cost, { cost = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(12); error = null }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            }
            // Margen con el precio y el costo escritos, y el precio sugerido si queda por debajo del mínimo
            if (priceCents != null && costCents != null && costCents > 0) {
                val marginBp = (priceCents - costCents) * 10_000 / costCents
                val minBp = warehouse.minMarginBp()
                val low = minBp > 0 && marginBp < minBp
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Margen: ${if (marginBp < 0) "-" else ""}${com.example.colmado.data.Percent.format(kotlin.math.abs(marginBp))}" +
                            if (low) " · por debajo del mínimo (${com.example.colmado.data.Percent.format(minBp)})" else "",
                        color = if (low || marginBp < 0) Danger else Success, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    )
                    if (low) TextLink("Usar ${warehouse.suggestedPrice(costCents).money()}", Success) { price = warehouse.suggestedPrice(costCents).centsText() }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Código de barras", barcode, { barcode = it.filter(Char::isLetterOrDigit).take(20); error = null }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                ScanButton("Apunta al código de barras del envase") { barcode = it.filter(Char::isLetterOrDigit).take(20); error = null }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Stock mínimo", minStock, { minStock = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(8) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            }
            ChoiceRow("Categoría") {
                Choice("Sin categoría", categoryId == null) { categoryId = null }
                categories.forEach { c -> Choice(c.name, categoryId == c.id) { categoryId = c.id } }
            }
            ChoiceRow("Unidad de medida") {
                units.forEach { u -> Choice("${u.name} (${u.abbreviation})", unitId == u.id) { unitId = u.id } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Favorito", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text("Aparece marcado con ★ en el Mostrador", color = Muted, fontSize = 13.sp)
                }
                Switch(favorite, { favorite = it }, colors = SwitchDefaults.colors(checkedTrackColor = ColmadoColors.Orange))
            }
            ChoiceRow("Dibujo") {
                ProductShape.entries.forEach { s ->
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (shape == s.name) ColmadoColors.Orange.copy(alpha = 0.18f) else ColmadoColors.Background)
                            .border(1.5.dp, if (shape == s.name) ColmadoColors.Orange else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { shape = s.name },
                        contentAlignment = Alignment.Center,
                    ) { ProductArt(s, Color(0xFF000000 or color.toLong(16)), Modifier.size(36.dp)) }
                }
            }
            ChoiceRow("Color") {
                artColors.forEach { hex ->
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF000000 or hex.toLong(16)))
                            .border(3.dp, if (hex == color) ColmadoColors.NavyText else Color(0xFFD5DFEF), CircleShape)
                            .clickable { color = hex },
                    )
                }
            }
            Notice(error, true)
            val valid = name.isNotBlank() && priceCents != null && costCents != null && minMilli != null
            ActionButton(if (product == null) "Crear producto" else "Guardar cambios", Modifier.fillMaxWidth(), enabled = valid) {
                val input = ProductInput(
                    name, categoryId, unitId, barcode.ifBlank { null }, costCents!!, priceCents!!, minMilli!!, favorite,
                    ProductArtKey.encode(shape, color),
                )
                if (product == null) {
                    products.create(input, session.user.id).fold({ onDone("Producto «${name.trim()}» creado") }, { error = it.message })
                } else {
                    val e = products.update(product.id, input, session.user.id)
                    if (e == null) onDone("Producto guardado") else error = e
                }
            }
            if (product != null) {
                val active = product.active == 1L
                // (el historial del costo va en su propia tarjeta, debajo)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextLink(if (active) "Desactivar (deja de venderse)" else "Volver a activar", if (active) Danger else ColmadoColors.Blue) {
                        products.setActive(product.id, !active, session.user.id)
                        onDone(if (active) "«${product.name}» desactivado" else "«${product.name}» activado")
                    }
                }
            }
        }
        if (product != null) UnbundleCard(session, db, deviceCode, product)
        if (product != null) CostHistoryCard(db, deviceCode, product)
    }
}

/** Cómo fue cambiando el costo del producto con cada entrada o producción (v13). */
@Composable
private fun CostHistoryCard(db: ColmadoDatabase, deviceCode: String, product: ProductsFull) {
    val history = remember(product.id) { com.example.colmado.data.AlertsService(db, deviceCode).costHistory(product.id) }
    var showAll by remember(product.id) { mutableStateOf(false) }
    AdminCard {
        SectionTitle("Historial del costo", "Cada compra o producción y cómo quedó el costo (${com.example.colmado.data.WarehouseSettings(db, deviceCode).costingMethod().label.lowercase()})")
        if (history.isEmpty()) Text("Todavía no hay entradas con costo de este producto.", color = Muted, fontSize = 14.sp)
        (if (showAll) history else history.take(6)).forEach { h ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (h.document ?: "—") + " · " + com.example.colmado.platform.formatDateTime(h.at),
                        color = if (h.cancelled) Muted else ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f),
                    )
                    if (h.cancelled) Text("Anulada", color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                val foreign = if (h.currencyCode != null && h.foreignCostCents != null)
                    " (${h.foreignCostCents.centsText()} ${h.currencyCode} a ${h.rateMicro?.let { com.example.colmado.data.Rates.format(it) } ?: "?"})" else ""
                Text(
                    "Entraron ${Quantities.format(h.qtyMilli)} ${product.unit_abbr} a ${h.purchaseCostCents.money()}" + foreign + (h.supplier?.let { " · $it" } ?: ""),
                    color = Muted, fontSize = 12.sp,
                )
                val up = h.costAfterCents > h.costBeforeCents
                val down = h.costAfterCents < h.costBeforeCents
                Text(
                    "Costo: ${h.costBeforeCents.money()} → ${h.costAfterCents.money()}" + when { up -> "  ▲"; down -> "  ▼"; else -> "" },
                    color = when { up -> Danger; down -> Success; else -> ColmadoColors.NavyText }, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
        if (history.size > 6) TextLink(if (showAll) "Ver menos" else "Ver todo (${history.size})") { showAll = !showAll }
    }
}

/**
 * Catálogo del mercado cubano: los productos que más se venden en las mipymes, por categorías.
 * Se eligen y se cargan sin precio ni costo (el costo llega con la entrada; el precio, al editarlos).
 */
@Composable
private fun MarketCatalogScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onDone: (String?) -> Unit) {
    val items = com.example.colmado.data.CubanMarket.items
    val missing = remember { com.example.colmado.data.CubanMarket.missing(db, deviceCode) }
    var selected by remember { mutableStateOf(missing) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val q = query.trim().lowercase()

    AlmacenScaffold("Productos del mercado cubano", onBack = { onDone(null) }) {
        AdminCard {
            SectionTitle("Elige los productos que vendes", "Los más vendidos hoy en las mipymes. Se cargan solo con su nombre y su categoría: sin precio ni costo.")
            Text("El costo se pone solo con la primera entrada. El precio lo pones tú en Productos; mientras no tenga precio, el Mostrador no deja venderlo.", color = Muted, fontSize = 12.sp)
            Field("Buscar", query, { query = it.take(40) })
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TextLink("Marcar todos") { selected = missing }
                TextLink("Quitar todos", Danger) { selected = emptySet() }
            }
        }
        com.example.colmado.data.CubanMarket.categories.forEach { category ->
            val inCategory = items.filter { it.category == category && (q.isEmpty() || it.name.lowercase().contains(q)) }
            if (inCategory.isEmpty()) return@forEach
            val available = inCategory.filter { it.name in missing }.map { it.name }
            val all = available.isNotEmpty() && available.all { it in selected }
            AdminCard {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = available.isNotEmpty()) {
                        selected = if (all) selected - available.toSet() else selected + available
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(all, onCheckedChange = null, enabled = available.isNotEmpty(),
                        colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = ColmadoColors.Blue))
                    Text(category, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Text("${available.count { it in selected }} de ${inCategory.size}", color = Muted, fontSize = 13.sp)
                }
                inCategory.forEach { item ->
                    val already = item.name !in missing
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !already) {
                            selected = if (item.name in selected) selected - item.name else selected + item.name
                        }.padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(!already && item.name in selected, onCheckedChange = null, enabled = !already,
                            colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = ColmadoColors.Blue))
                        Text(item.name, color = if (already) Muted else ColmadoColors.NavyText, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        if (already) Text("Ya está", color = Success, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Notice(error, true)
        ActionButton(
            if (selected.isEmpty()) "Elige al menos un producto" else "Cargar ${selected.size} productos",
            Modifier.fillMaxWidth(), enabled = selected.isNotEmpty(),
        ) {
            com.example.colmado.data.CubanMarket.load(db, deviceCode, session.user.id, items.filter { it.name in selected }).fold(
                onSuccess = { n -> onDone("$n productos cargados sin precio ni costo. Ponles precio en Productos antes de venderlos; el costo llegará con la primera entrada.") },
                onFailure = { error = it.message ?: "No se pudieron cargar" },
            )
        }
    }
}

/**
 * Importar desde Excel: la lista leída del archivo (Categoría · Descripción · Costo · Precio de venta)
 * para revisarla; se crean los marcados, con su costo y su precio, sin existencias.
 */
@Composable
private fun ExcelImportScreen(session: Session, db: ColmadoDatabase, deviceCode: String, items: List<com.example.colmado.data.ImportItem>, onDone: (String?) -> Unit) {
    val available = items.filterNot { it.exists }.map { it.name }.toSet()
    var selected by remember { mutableStateOf(available) }
    var error by remember { mutableStateOf<String?>(null) }
    fun money(c: Long) = "$" + (c / 100) + "." + (c % 100).toString().padStart(2, '0')

    AlmacenScaffold("Importar productos desde Excel", onBack = { onDone(null) }) {
        AdminCard {
            SectionTitle("${items.size} productos en el Excel", "Revisa la lista y desmarca los que no quieras. Cada producto se crea con su costo y su precio de venta, en su categoría y con la unidad «Unidad». Las existencias llegan con las entradas al almacén.")
            if (items.size != available.size) Text("${items.size - available.size} ya están en Productos y no se repiten.", color = Muted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TextLink("Marcar todos") { selected = available }
                TextLink("Quitar todos", Danger) { selected = emptySet() }
            }
        }
        items.groupBy { it.category ?: "Sin categoría" }.forEach { (category, inCategory) ->
            AdminCard {
                Text(category, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
                inCategory.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !item.exists) {
                            selected = if (item.name in selected) selected - item.name else selected + item.name
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(!item.exists && item.name in selected, onCheckedChange = null, enabled = !item.exists,
                            colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = ColmadoColors.Blue))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = if (item.exists) Muted else ColmadoColors.NavyText, fontSize = 15.sp)
                            Text("Costo ${money(item.costCents)} · Precio ${money(item.priceCents)}", color = Muted, fontSize = 12.sp)
                        }
                        if (item.exists) Text("Ya está", color = Success, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Notice(error, true)
        ActionButton(
            if (selected.isEmpty()) "Elige al menos un producto" else "Importar ${selected.size} productos",
            Modifier.fillMaxWidth(), enabled = selected.isNotEmpty(),
        ) {
            com.example.colmado.data.ProductImport.load(db, deviceCode, session.user.id, items.filter { it.name in selected }).fold(
                onSuccess = { n -> onDone("$n productos importados con su costo y su precio. Las existencias llegan con las entradas al almacén.") },
                onFailure = { error = it.message ?: "No se pudieron importar" },
            )
        }
    }
}

/**
 * Desagregación (v14): una caja que también se vende suelta. Se activa en la caja; Colmado crea el
 * producto suelto, con su propio precio, y la caja se desagrega al darle salida o en el área.
 */
@Composable
private fun UnbundleCard(session: Session, db: ColmadoDatabase, deviceCode: String, product: ProductsFull) {
    val service = remember { com.example.colmado.data.UnbundleService(db, deviceCode) }
    var version by remember { mutableIntStateOf(0) }
    val info = remember(product.id, version) { service.infoOf(product.id) }
    val fromBox = remember(product.id, version) { if (info == null) service.boxOf(product.id) else null }
    var enabled by remember(product.id, version) { mutableStateOf(info != null) }
    var units by remember(product.id, version) { mutableStateOf(info?.let { Quantities.format(it.unitsMilli) } ?: "") }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    AdminCard {
        // El suelto: solo dice de qué caja sale
        if (fromBox != null) {
            SectionTitle("Producto suelto", "Sale de desagregar «${fromBox.boxName}» (${Quantities.format(fromBox.unitsMilli)} ${fromBox.looseUnit} por ${fromBox.boxUnit}). Su costo viene de la caja; su precio es el de este producto.")
            return@AdminCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionTitle("Se puede desagregar", "Para lo que se compra en cajas y también se vende suelto (cigarros, cervezas, refrescos…)")
            }
            Switch(enabled, { enabled = it; notice = null }, colors = SwitchDefaults.colors(checkedTrackColor = ColmadoColors.Orange))
        }
        notice?.let { Notice(it.first, it.second) }
        if (enabled) {
            Field("Unidades que trae cada ${product.unit_abbr}", units, { units = it.filter { c -> c.isDigit() }.take(4); notice = null }, keyboard = KeyboardType.Number)
            info?.let { Text("Producto suelto: ${it.looseName}. Ponle su precio de venta en su ficha (puede ser mayor que su parte de la caja).", color = Muted, fontSize = 13.sp) }
                ?: Text("Al guardar se crea el producto suelto «… (suelto)», en unidades y sin precio. Su costo será el de la caja ÷ las unidades.", color = Muted, fontSize = 13.sp)
            ActionButton(if (info == null) "Activar desagregación" else "Guardar unidades", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = units.isNotBlank()) {
                val u = (units.toLongOrNull() ?: 0) * com.example.colmado.data.Qty.ONE
                service.enable(product.id, u, session.user.id).fold(
                    onSuccess = { notice = (if (info == null) "Listo: se creó el producto suelto. Ponle su precio en Productos." else "Unidades guardadas") to false; version++ },
                    onFailure = { notice = (it.message ?: "No se pudo") to true },
                )
            }
        } else if (info != null) {
            Text("Al desactivarla, el producto suelto y su historial se conservan.", color = Muted, fontSize = 13.sp)
            ActionButton("Desactivar desagregación", Modifier.fillMaxWidth(), color = Danger) {
                service.disable(product.id, session.user.id); notice = "Desagregación desactivada" to false; version++
            }
        }
    }
}
