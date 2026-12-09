package com.example.colmado.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.CostingMethod
import com.example.colmado.data.DocumentType
import com.example.colmado.data.ReasonDirection
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.session.Session
import com.example.colmado.ui.theme.ColmadoColors

private typealias NoticeState = Pair<String, Boolean>?

/** Administración → Configuración de almacén: nomencladores, reglas de existencias, valoración y numeración. */
@Composable
fun WarehouseConfigScreen(session: Session, warehouse: WarehouseSettings, onBack: () -> Unit) {
    val userId = session.user.id
    AdminScaffold("Configuración de almacén", onBack) {
        UnitsCard(warehouse, userId)
        CategoriesCard(warehouse, userId)
        ReasonsCard(warehouse, userId)
        StockRulesCard(warehouse, userId)
        CostingCard(warehouse, userId)
        MarginCard(warehouse, userId)
        NumberingCard(warehouse, userId)
    }
}

// ---------------------------------------------------------------- Unidades

@Composable
private fun UnitsCard(warehouse: WarehouseSettings, userId: String) {
    var version by remember { mutableIntStateOf(0) }
    val units = remember(version) { warehouse.units() }
    val suggested = remember(version) { warehouse.suggestedUnits() }
    var notice by remember { mutableStateOf<NoticeState>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    fun done(e: String?, ok: String) { notice = (e ?: ok) to (e != null); if (e == null) { editing = null; adding = false }; version++ }

    AdminCard {
        SectionTitle("Unidades de medida", "Cómo se venden y cuentan los productos")
        Notice(notice?.first, notice?.second ?: false)
        units.forEach { u ->
            if (editing == u.id) {
                UnitForm(u.name, u.abbreviation, u.allows_decimals == 1L, "Guardar",
                    onCancel = { editing = null },
                    onDelete = { done(warehouse.deleteUnit(u.id, userId), "Unidad quitada") },
                ) { n, a, d -> done(warehouse.updateUnit(u.id, n, a, d, userId), "Unidad guardada") }
            } else {
                ItemRow(u.name, "${u.abbreviation} · ${if (u.allows_decimals == 1L) "admite decimales (1,5)" else "solo enteros"}") {
                    TextLink("Editar") { editing = u.id; adding = false }
                }
            }
        }
        Suggestions("Toca para añadir", suggested.map { "${it.name} (${it.abbreviation})" }) { i ->
            val s = suggested[i]
            done(warehouse.addUnit(s.name, s.abbreviation, s.decimals, userId), "Unidad «${s.name}» añadida")
        }
        if (adding) {
            UnitForm("", "", false, "Añadir", onCancel = { adding = false }, onDelete = null) { n, a, d ->
                done(warehouse.addUnit(n, a, d, userId), "Unidad añadida")
            }
        } else {
            TextLink("+ Otra unidad") { adding = true; editing = null }
        }
    }
}

@Composable
private fun UnitForm(
    name0: String, abbr0: String, decimals0: Boolean, action: String,
    onCancel: () -> Unit, onDelete: (() -> Unit)?, onSave: (String, String, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(name0) }
    var abbr by remember { mutableStateOf(abbr0) }
    var decimals by remember { mutableStateOf(decimals0) }
    EditBox {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Nombre", name, { name = it.take(25) }, Modifier.weight(1f), capitalize = true)
            Field("Abrev.", abbr, { abbr = it.take(6) }, Modifier.width(100.dp))
        }
        SwitchRow("Admite decimales (p. ej. 1,5 kg)", decimals) { decimals = it }
        FormButtons(action, name.isNotBlank() && abbr.isNotBlank(), onCancel, onDelete) { onSave(name, abbr, decimals) }
    }
}

// ---------------------------------------------------------------- Categorías

@Composable
private fun CategoriesCard(warehouse: WarehouseSettings, userId: String) {
    var version by remember { mutableIntStateOf(0) }
    val categories = remember(version) { warehouse.categories() }
    val suggested = remember(version) { warehouse.suggestedCategories() }
    var notice by remember { mutableStateOf<NoticeState>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    fun done(e: String?, ok: String) { notice = (e ?: ok) to (e != null); if (e == null) editing = null; version++ }

    AdminCard {
        SectionTitle("Categorías de productos", "Filtros del Mostrador y del Inventario")
        Notice(notice?.first, notice?.second ?: false)
        categories.forEach { c ->
            if (editing == c.id) {
                var name by remember(c.id) { mutableStateOf(c.name) }
                EditBox {
                    Field("Nombre", name, { name = it.take(30) }, capitalize = true)
                    FormButtons("Guardar", name.isNotBlank() && name != c.name, { editing = null },
                        { done(warehouse.deleteCategory(c.id, userId), "Categoría quitada") },
                    ) { done(warehouse.renameCategory(c.id, name, userId), "Categoría guardada") }
                }
            } else {
                ItemRow(c.name, null) { TextLink("Editar") { editing = c.id } }
            }
        }
        Suggestions("Toca para añadir", suggested) { i -> done(warehouse.addCategory(suggested[i], userId), "Categoría «${suggested[i]}» añadida") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Otra categoría", newName, { newName = it.take(30) }, Modifier.weight(1f), capitalize = true)
            ActionButton("Añadir", Modifier.width(96.dp), color = ColmadoColors.Blue, enabled = newName.isNotBlank()) {
                val e = warehouse.addCategory(newName, userId)
                if (e == null) newName = ""
                done(e, "Categoría añadida")
            }
        }
    }
}

// ---------------------------------------------------------------- Motivos de ajuste

@Composable
private fun ReasonsCard(warehouse: WarehouseSettings, userId: String) {
    var version by remember { mutableIntStateOf(0) }
    val reasons = remember(version) { warehouse.reasons() }
    val suggested = remember(version) { warehouse.suggestedReasons() }
    var notice by remember { mutableStateOf<NoticeState>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    fun done(e: String?, ok: String) { notice = (e ?: ok) to (e != null); if (e == null) { editing = null; adding = false }; version++ }

    AdminCard {
        SectionTitle("Motivos de ajuste", "Al ajustar existencias hay que elegir uno: así la auditoría explica cada diferencia")
        Notice(notice?.first, notice?.second ?: false)
        reasons.forEach { r ->
            val direction = ReasonDirection.entries.firstOrNull { it.name == r.direction } ?: ReasonDirection.BOTH
            if (editing == r.id) {
                ReasonForm(r.name, direction, "Guardar", onCancel = { editing = null }) { n, d ->
                    done(warehouse.updateReason(r.id, n, d, userId), "Motivo guardado")
                }
            } else {
                ItemRow(r.name, direction.label, dimmed = r.active == 0L) {
                    TextLink("Editar") { editing = r.id; adding = false }
                    Switch(
                        checked = r.active == 1L,
                        onCheckedChange = { on ->
                            warehouse.setReasonActive(r.id, on, userId)
                            done(null, if (on) "«${r.name}» activado" else "«${r.name}» desactivado")
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = ColmadoColors.Blue),
                    )
                }
            }
        }
        Suggestions("Toca para añadir", suggested.map { it.name }) { i ->
            val s = suggested[i]
            done(warehouse.addReason(s.name, s.direction, userId), "Motivo «${s.name}» añadido")
        }
        if (adding) {
            ReasonForm("", ReasonDirection.OUT, "Añadir", onCancel = { adding = false }) { n, d -> done(warehouse.addReason(n, d, userId), "Motivo añadido") }
        } else {
            TextLink("+ Otro motivo") { adding = true; editing = null }
        }
    }
}

@Composable
private fun ReasonForm(name0: String, direction0: ReasonDirection, action: String, onCancel: () -> Unit, onSave: (String, ReasonDirection) -> Unit) {
    var name by remember { mutableStateOf(name0) }
    var direction by remember { mutableStateOf(direction0) }
    EditBox {
        Field("Motivo", name, { name = it.take(40) }, capitalize = true)
        ReasonDirection.entries.forEach { d -> RadioRow(d.label, null, direction == d) { direction = d } }
        FormButtons(action, name.isNotBlank(), onCancel, null) { onSave(name, direction) }
    }
}

// ---------------------------------------------------------------- Reglas de existencias

@Composable
private fun StockRulesCard(warehouse: WarehouseSettings, userId: String) {
    var version by remember { mutableIntStateOf(0) }
    val negative = remember(version) { warehouse.allowNegativeStock() }
    val confirm = remember(version) { warehouse.transferRequiresConfirmation() }
    val minStock = remember(version) { warehouse.defaultMinStockMilli() }
    var minText by remember(minStock) { mutableStateOf(formatQty(minStock)) }
    var notice by remember { mutableStateOf<NoticeState>(null) }
    val parsedMin = parseQty(minText)

    AdminCard {
        SectionTitle("Reglas de existencias")
        Notice(notice?.first, notice?.second ?: false)
        SwitchRow(
            "Vender sin existencias",
            negative,
            if (negative) "Se puede vender aunque el stock esté en 0 (quedará en negativo)" else "La venta se bloquea cuando no hay existencias",
        ) { warehouse.setAllowNegativeStock(it, userId); notice = "Regla guardada" to false; version++ }
        SwitchRow(
            "Confirmar recepción de transferencias",
            confirm,
            if (confirm) "El área que recibe confirma lo recibido antes de sumarlo" else "La mercancía se da por recibida al enviarla",
        ) { warehouse.setTransferRequiresConfirmation(it, userId); notice = "Regla guardada" to false; version++ }
        Text("Stock mínimo por defecto", color = ColmadoColors.NavyText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text("Se propone al crear un producto; por debajo se avisa que se está agotando.", color = Muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Cantidad", minText, { minText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(8) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            ActionButton("Guardar", Modifier.width(110.dp), color = ColmadoColors.Blue, enabled = parsedMin != null && parsedMin != minStock) {
                val e = warehouse.setDefaultMinStockMilli(parsedMin!!, userId)
                notice = (e ?: "Stock mínimo guardado") to (e != null); version++
            }
        }
    }
}

// ---------------------------------------------------------------- Valoración

@Composable
private fun CostingCard(warehouse: WarehouseSettings, userId: String) {
    var current by remember { mutableStateOf(warehouse.costingMethod()) }
    AdminCard {
        SectionTitle("Valoración del inventario", "Cómo se calcula el costo para reportes y ganancias")
        CostingMethod.entries.forEach { m ->
            RadioRow(m.label, m.description, current == m) {
                warehouse.setCostingMethod(m, userId); current = m
            }
        }
    }
}

// ---------------------------------------------------------------- Margen

@Composable
private fun MarginCard(warehouse: WarehouseSettings, userId: String) {
    val pct = { bp: Long -> if (bp <= 0) "" else com.example.colmado.data.Percent.format(bp).removeSuffix(" %") }
    var min by remember { mutableStateOf(pct(warehouse.minMarginBp())) }
    var target by remember { mutableStateOf(pct(warehouse.targetMarginBp())) }
    var notice by remember { mutableStateOf<NoticeState>(null) }
    AdminCard {
        SectionTitle(
            "Margen de ganancia",
            "Con precios que cambian, el costo sube con cada compra cara y el precio de venta no. Colmado avisa en Alertas de los productos que quedan por debajo del margen mínimo y sugiere un precio.",
        )
        Notice(notice?.first, notice?.second ?: false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Margen mínimo (%)", min, { min = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(6); notice = null }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            Field("Margen del precio sugerido (%)", target, { target = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(6); notice = null }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
        }
        Text("Ejemplo: con 30 %, un producto que cuesta $100 debería venderse al menos a $130. Déjalo vacío para no recibir avisos. El precio sugerido se redondea hacia arriba al peso entero.", color = Muted, fontSize = 12.sp)
        ActionButton("Guardar margen", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
            val minBp = if (min.isBlank()) 0L else com.example.colmado.data.Percent.parse(min) ?: return@ActionButton run { notice = "Revisa el margen mínimo" to true }
            val targetBp = if (target.isBlank()) 0L else com.example.colmado.data.Percent.parse(target) ?: return@ActionButton run { notice = "Revisa el margen del precio sugerido" to true }
            val e = warehouse.setMargins(minBp, targetBp, userId)
            notice = (e ?: if (minBp == 0L) "Avisos de margen desactivados" else "Margen guardado") to (e != null)
        }
    }
}

// ---------------------------------------------------------------- Numeración

@Composable
private fun NumberingCard(warehouse: WarehouseSettings, userId: String) {
    var version by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<NoticeState>(null) }
    var editing by remember { mutableStateOf<DocumentType?>(null) }
    AdminCard {
        SectionTitle("Numeración de documentos", "Prefijo y consecutivo de comprobantes y reportes")
        Notice(notice?.first, notice?.second ?: false)
        DocumentType.entries.forEach { type ->
            val prefix = remember(version, type) { warehouse.prefix(type) }
            val next = remember(version, type) { warehouse.nextNumber(type) }
            if (editing == type) {
                var p by remember(type) { mutableStateOf(prefix) }
                var n by remember(type) { mutableStateOf(next.toString()) }
                EditBox {
                    Text(type.label, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Prefijo", p, { p = it.uppercase().filter(Char::isLetterOrDigit).take(5) }, Modifier.weight(1f))
                        Field("Próximo n.º", n, { n = it.filter(Char::isDigit).take(7) }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                    }
                    Text("El número solo puede aumentar (p. ej. para seguir una numeración en papel).", color = Muted, fontSize = 12.sp)
                    FormButtons("Guardar", p.isNotBlank() && n.toLongOrNull() != null, { editing = null }, null) {
                        val e = (if (p != prefix) warehouse.setPrefix(type, p, userId) else null)
                            ?: n.toLong().let { if (it != next) warehouse.setNextNumber(type, it, userId) else null }
                        notice = (e ?: "Numeración de «${type.label}» guardada") to (e != null)
                        if (e == null) editing = null
                        version++
                    }
                }
            } else {
                ItemRow(type.label, "Próximo: ${prefix}-${next.toString().padStart(4, '0')}") {
                    TextLink("Editar") { editing = type }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Piezas comunes

@Composable
private fun ItemRow(title: String, subtitle: String?, dimmed: Boolean = false, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, color = if (dimmed) Muted else ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        actions()
    }
}

@Composable
private fun EditBox(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.5.dp, ColmadoColors.Blue, RoundedCornerShape(12.dp))
            .background(Color.White).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun FormButtons(action: String, enabled: Boolean, onCancel: () -> Unit, onDelete: (() -> Unit)?, onSave: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onDelete != null) ActionButton("Quitar", Modifier.weight(1f), color = Danger, onClick = onDelete)
        ActionButton("Cancelar", Modifier.weight(1f), color = Muted, onClick = onCancel)
        ActionButton(action, Modifier.weight(1f), color = ColmadoColors.Blue, enabled = enabled, onClick = onSave)
    }
}

/** Nomenclador: chips con lo que aún no se ha añadido. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Suggestions(title: String, items: List<String>, onPick: (Int) -> Unit) {
    if (items.isEmpty()) return
    Text(title, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, label ->
            Text(
                "+ $label",
                color = ColmadoColors.Blue, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Color(0xFFBFD2F2), RoundedCornerShape(50))
                    .background(Color(0xFFEFF4FD)).clickable { onPick(i) }.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = ColmadoColors.NavyText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 13.sp)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = ColmadoColors.Blue))
    }
}

@Composable
private fun RadioRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .background(if (selected) Color(0xFFEFF4FD) else Color.Transparent).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = ColmadoColors.Blue), modifier = Modifier.padding(horizontal = 8.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = ColmadoColors.NavyText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 13.sp)
        }
    }
}

/** 2500 → "2,5"; 3000 → "3" */
private fun formatQty(milli: Long): String {
    val frac = (milli % 1000).toString().padStart(3, '0').trimEnd('0')
    return (milli / 1000).toString() + if (frac.isEmpty()) "" else ",$frac"
}

/** "2,5" → 2500; null si no es válido. */
private fun parseQty(text: String): Long? {
    val clean = text.trim().replace(',', '.')
    if (!Regex("\\d{1,7}(\\.\\d{1,3})?").matches(clean)) return null
    val (int, frac) = clean.split('.').let { it[0] to it.getOrElse(1) { "" } }
    return int.toLong() * 1000 + frac.padEnd(3, '0').toLong()
}
