package com.example.colmado.ui.almacen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.example.colmado.data.ProductService
import com.example.colmado.data.Qty
import com.example.colmado.data.Quantities
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.theme.ColmadoColors

/** Almacén → Inventario general: existencias de cada producto por ubicación y su valor al costo. */
@Composable
fun InventoryScreen(db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val products = remember { ProductService(db, deviceCode).all().filter { it.active == 1L } }
    val locations = remember { db.locationsQueries.selectActive().executeAsList() }
    // producto → (ubicación → cantidad)
    // Solo lo que ha entrado alguna vez (un producto recién creado o del catálogo no está en el inventario hasta su primera entrada)
    val stock = remember { db.stockQueries.stockRows().executeAsList().groupBy({ it.product_id }, { it.location_id to it.qty_milli }).mapValues { it.value.toMap() } }
    var locationId by remember { mutableStateOf<String?>(null) } // null = todas
    var query by remember { mutableStateOf("") }
    var onlyAlerts by remember { mutableStateOf(false) }

    fun qtyOf(productId: String): Long = stock[productId]?.let { m -> if (locationId == null) m.values.sum() else m[locationId] ?: 0 } ?: 0

    AlmacenScaffold("Inventario general", onBack) {
        ChoiceRow(null) {
            Choice("Todas las ubicaciones", locationId == null) { locationId = null }
            locations.forEach { l -> Choice(l.name, locationId == l.id) { locationId = l.id } }
        }
        Field("Buscar producto", query, { query = it })
        ChoiceRow(null) {
            Choice("Todos", !onlyAlerts) { onlyAlerts = false }
            Choice("Bajo el mínimo o agotados", onlyAlerts, accent = Danger) { onlyAlerts = true }
        }
        val q = query.trim().lowercase()
        val rows = products.filter { p ->
            val qty = qtyOf(p.id)
            val inInventory = stock[p.id]?.let { m -> locationId == null || m.containsKey(locationId) } == true
            inInventory &&
            (q.isEmpty() || p.name.lowercase().contains(q) || (p.barcode ?: "").contains(q)) && (!onlyAlerts || qty <= p.min_stock_milli)
        }
        val totalValue = rows.sumOf { p -> maxOf(0L, qtyOf(p.id)) * p.cost_cents / Qty.ONE }
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Valor del inventario (al costo)", color = Muted, fontSize = 13.sp)
                    Text(totalValue.money(), color = ColmadoColors.NavyText, fontSize = 24.sp, fontWeight = FontWeight.Black)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${rows.size} productos", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    val alerts = rows.count { qtyOf(it.id) <= it.min_stock_milli }
                    if (alerts > 0) Text("$alerts bajo el mínimo", color = Danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (rows.isEmpty() && query.isBlank() && !onlyAlerts) Text(if (products.isEmpty()) "No hay productos. Créalos en Almacén › Productos." else "Todavía no ha entrado mercancía. Los productos aparecen aquí con su primera entrada al almacén.", color = Muted)
        rows.forEach { p ->
            val qty = qtyOf(p.id)
            val (label, color) = when {
                qty <= 0 -> "Agotado" to Danger
                qty <= p.min_stock_milli -> "Bajo el mínimo" to Warning
                else -> null to Success
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProductThumb(p.image_path, p.category_name)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(p.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Desglose por ubicación cuando se ven todas
                    val breakdown = if (locationId == null) {
                        locations.mapNotNull { l -> stock[p.id]?.get(l.id)?.takeIf { it != 0L }?.let { "${l.name}: ${Quantities.format(it)}" } }.joinToString(" · ")
                    } else "Costo ${p.cost_cents.money()} · Precio ${p.price_cents.money()}"
                    Text(breakdown.ifEmpty { "Sin existencias" }, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    label?.let { Text(it, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(Quantities.format(qty), color = if (qty <= 0) Danger else ColmadoColors.NavyText, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Text(p.unit_abbr, color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}
