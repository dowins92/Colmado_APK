package com.example.colmado.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.BusinessSettings
import com.example.colmado.data.CurrencyService
import com.example.colmado.data.LocationService
import com.example.colmado.data.Nomenclators
import com.example.colmado.data.Percent
import com.example.colmado.data.Rates
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Currency
import com.example.colmado.platform.formatDateTime
import com.example.colmado.session.Session
import com.example.colmado.ui.about.LicenseInfoCard
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money

// ---------------------------------------------------------------- Monedas y tasas

/** Moneda base de los precios, monedas permitidas para cobrar y sus tasas de cambio. */
@Composable
fun CurrenciesScreen(session: Session, currencies: CurrencyService, onBack: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    val all = remember(version) { currencies.all() }
    val base = all.firstOrNull { it.is_base == 1L }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var adding by remember { mutableStateOf(false) }

    AdminScaffold("Monedas y tasas", onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            SectionTitle("Moneda base", "Los precios de los productos están en esta moneda")
            if (base != null) {
                CurrencyEditor(base, isBase = true) { name, symbol ->
                    val e = currencies.update(base.code, name, symbol, session.user.id)
                    notice = (e ?: "Moneda base actualizada") to (e != null); version++
                }
            }
        }
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionTitle("Otras monedas", "El cliente puede pagar en ellas; se convierte con la tasa vigente")
                }
                if (!adding) TextLink("+ Añadir") { adding = true }
            }
            if (adding) AddCurrencyForm(
                existing = all.map { it.code }.toSet(),
                onCancel = { adding = false },
                onAdd = { code, name, symbol ->
                    currencies.add(code, name, symbol, session.user.id).also {
                        if (it == null) { adding = false; notice = "Moneda añadida: indica su tasa de cambio" to false; version++ }
                    }
                },
            )
            all.filter { it.is_base == 0L }.forEach { c ->
                ForeignCurrency(c, base, currencies, session, onChanged = { msg, err -> notice = msg to err; version++ })
            }
            if (all.none { it.is_base == 0L } && !adding) Text("Solo se cobra en ${base?.code ?: "moneda base"}.", color = Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun CurrencyEditor(currency: Currency, isBase: Boolean, onSave: (String, String) -> Unit) {
    var name by remember(currency.code) { mutableStateOf(currency.name) }
    var symbol by remember(currency.code) { mutableStateOf(currency.symbol) }
    Text(currency.code + if (isBase) " · base" else "", color = ColmadoColors.Blue, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Field("Nombre", name, { name = it.take(30) }, Modifier.weight(1f), capitalize = true)
        Field("Símbolo", symbol, { symbol = it.take(4) }, Modifier.width(110.dp))
    }
    ActionButton("Guardar", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = name != currency.name || symbol != currency.symbol) {
        onSave(name, symbol)
    }
}

@Composable
private fun AddCurrencyForm(existing: Set<String>, onCancel: () -> Unit, onAdd: (String, String, String) -> String?) {
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Nomenclador de monedas: un toque rellena el formulario
        val suggested = remember(existing) { Nomenclators.currencies.filter { it.code !in existing } }
        Suggestions("Elige una o escribe otra", suggested.map { "${it.code} · ${it.name}" }) { i ->
            suggested[i].let { code = it.code; name = it.name; symbol = it.symbol; error = null }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("Código", code, { code = it.uppercase().filter(Char::isLetter).take(3); error = null }, Modifier.width(110.dp))
            Field("Nombre", name, { name = it.take(30); error = null }, Modifier.weight(1f), capitalize = true)
        }
        Field("Símbolo (p. ej. US$)", symbol, { symbol = it.take(4); error = null })
        Notice(error, true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton("Cancelar", Modifier.weight(1f), color = Muted, onClick = onCancel)
            ActionButton("Añadir", Modifier.weight(1f), enabled = code.length == 3 && name.isNotBlank() && symbol.isNotBlank()) {
                error = onAdd(code, name, symbol)
            }
        }
    }
}

@Composable
private fun ForeignCurrency(
    c: Currency,
    base: Currency?,
    currencies: CurrencyService,
    session: Session,
    onChanged: (String, Boolean) -> Unit,
) {
    // setRate no cambia updated_at: este contador fuerza a releer la tasa tras «Fijar»
    var rateVersion by remember(c.code) { mutableIntStateOf(0) }
    val rate = remember(c.code, c.updated_at, rateVersion) { currencies.currentRate(c.code) }
    val history = remember(c.code, rate) { currencies.history(c.code, 5) }
    var newRate by remember(c.code) { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${c.code} · ${c.name} (${c.symbol})", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                Text(
                    if (rate != null) "1 ${c.code} = ${Rates.format(rate)} ${base?.code ?: ""}" else "Sin tasa: no se puede cobrar todavía",
                    color = if (rate != null) ColmadoColors.Blue else Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                )
            }
            Switch(
                checked = c.active == 1L,
                onCheckedChange = { on ->
                    currencies.setActive(c.code, on, session.user.id)
                    onChanged(if (on) "${c.code} permitida para cobrar" else "${c.code} ya no se acepta", false)
                },
                colors = SwitchDefaults.colors(checkedTrackColor = ColmadoColors.Blue),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Field("Nueva tasa (${base?.code ?: "base"} por 1 ${c.code})", newRate, { newRate = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(14) },
                Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            ActionButton("Fijar", Modifier.width(90.dp), color = ColmadoColors.Blue, enabled = Rates.parse(newRate) != null) {
                val e = currencies.setRate(c.code, Rates.parse(newRate)!!, session.user.id)
                if (e == null) { newRate = ""; rateVersion++ }
                onChanged(e ?: "Tasa de ${c.code} actualizada", e != null)
            }
        }
        if (history.size > 1) {
            Text(
                "Anteriores: " + history.drop(1).joinToString(" · ") { "${Rates.format(it.rate_micro)} (${formatDateTime(it.created_at).substringBefore(' ')})" },
                color = Muted, fontSize = 12.sp,
            )
        }
    }
}

// ---------------------------------------------------------------- Impuestos y recargos

/** Recargo por pago con transferencia: % que se suma al total y paga el cliente. */
@Composable
fun TaxesScreen(session: Session, settings: BusinessSettings, onBack: () -> Unit) {
    var current by remember { mutableStateOf(settings.transferSurchargeBp()) }
    var text by remember { mutableStateOf(Percent.format(current).removeSuffix(" %")) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val parsed = Percent.parse(text)
    AdminScaffold("Impuestos y recargos", onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            SectionTitle("Recargo por pago con transferencia", "Se suma al total cuando el cliente paga por transferencia y aparece aparte en el comprobante")
            Field("Porcentaje (%)", text, { text = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(6) }, keyboard = KeyboardType.Decimal)
            if (parsed != null) {
                val example = 10_000L
                val surcharge = (example * parsed + 5_000) / 10_000
                Text(
                    "Ejemplo: una venta de ${example.money()} pagada por transferencia se cobra ${(example + surcharge).money()} " +
                        "(${example.money()} + ${surcharge.money()} de recargo).",
                    color = ColmadoColors.NavyText, fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ColmadoColors.Background).padding(10.dp),
                )
            } else {
                Text("Escribe un porcentaje entre 0 y 100 (p. ej. 10 o 2,5).", color = Danger, fontSize = 13.sp)
            }
            ActionButton("Guardar", Modifier.fillMaxWidth(), enabled = parsed != null && parsed != current) {
                val e = settings.setTransferSurchargeBp(parsed!!, session.user.id)
                if (e == null) current = parsed
                notice = (e ?: "Recargo guardado: ${Percent.format(parsed)}") to (e != null)
            }
            Text("Actual: ${Percent.format(current)}", color = Muted, fontSize = 13.sp)
        }
    }
}

// ---------------------------------------------------------------- Áreas y almacenes

@Composable
fun LocationsScreen(session: Session, locations: LocationService, onBack: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    val all = remember(version) { locations.all() }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var newName by remember { mutableStateOf("") }
    var newKind by remember { mutableStateOf("SALES_AREA") }
    var toRemove by remember { mutableStateOf<com.example.colmado.db.Location?>(null) }
    AdminScaffold("Áreas y almacenes", onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            SectionTitle("Ubicaciones", "Cada una tiene sus propias existencias")
            all.forEach { loc ->
                LocationRow(
                    loc.id, loc.name, kindLabel(loc.kind),
                    onRemove = if (loc.kind == "CENTRAL") null else ({ toRemove = loc; notice = null }),
                ) { name ->
                    val e = locations.rename(loc.id, name, session.user.id)
                    notice = (e ?: "Nombre guardado") to (e != null); version++
                }
            }
        }
        AdminCard {
            SectionTitle("Añadir ubicación")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // El área de elaboración solo si la licencia incluye el módulo Elaboración
                val withProduction = com.example.colmado.licensing.LocalLicenseAccess.current.license?.modules?.contains(com.example.colmado.licensing.LicenseModule.Elaboracion) == true
                (listOf("SALES_AREA" to "Área de venta", "WAREHOUSE" to "Almacén") + if (withProduction) listOf("PRODUCTION" to "Elaboración") else emptyList()).forEach { (kind, label) ->
                    ActionButton(label, Modifier.weight(1f), color = if (newKind == kind) ColmadoColors.Blue else Muted) { newKind = kind }
                }
            }
            Field("Nombre", newName, { newName = it.take(40) }, capitalize = true)
            ActionButton("Añadir", Modifier.fillMaxWidth(), enabled = newName.isNotBlank()) {
                val e = locations.add(newName, newKind, session.user.id)
                if (e == null) newName = ""
                notice = (e ?: "Ubicación añadida") to (e != null); version++
            }
        }
    }
    toRemove?.let { loc ->
        RemoveLocationDialog(loc.name, onDismiss = { toRemove = null }) {
            val e = locations.remove(loc.id, session.user.id)
            notice = (e ?: "«${loc.name}» eliminada") to (e != null)
            toRemove = null; version++
        }
    }
}

/** Confirmación para eliminar un área o almacén. */
@Composable
private fun RemoveLocationDialog(name: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = androidx.compose.ui.graphics.Color.White,
        title = { Text("¿Eliminar «$name»?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = { Text("Solo se puede si está vacía y sin nada pendiente. Su historial (ventas, cierres, movimientos) se conserva, y los usuarios que trabajaban en ella dejan de tenerla asignada.", color = Muted) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onConfirm) { Text("Eliminar", color = Danger, fontWeight = FontWeight.Bold) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private fun kindLabel(kind: String) = when (kind) {
    "CENTRAL" -> "Almacén central"
    "WAREHOUSE" -> "Almacén"
    "PRODUCTION" -> "Área de elaboración"
    else -> "Área de venta"
}

@Composable
private fun LocationRow(id: String, name: String, kind: String, onRemove: (() -> Unit)? = null, onRename: (String) -> Unit) {
    var editing by remember(id) { mutableStateOf(false) }
    var value by remember(id, name) { mutableStateOf(name) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                Text(kind, color = Muted, fontSize = 12.sp)
            }
            TextLink(if (editing) "Cancelar" else "Renombrar") { editing = !editing; value = name }
            if (onRemove != null && !editing) {
                Spacer(Modifier.width(14.dp))
                TextLink("Eliminar", Danger, onRemove)
            }
        }
        if (editing) {
            Field("Nuevo nombre", value, { value = it.take(40) }, capitalize = true)
            ActionButton("Guardar", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = value.isNotBlank() && value != name) {
                onRename(value); editing = false
            }
        }
    }
}

// ---------------------------------------------------------------- Licencia

@Composable
fun LicenseAdminScreen(onLoadLicense: () -> Unit, onBack: () -> Unit) {
    AdminScaffold("Licencia", onBack) {
        LicenseInfoCard(onLoadLicense)
    }
}

// ---------------------------------------------------------------- Auditoría

private val actionLabels = mapOf(
    "LOGIN" to "Inició sesión", "LOGOUT" to "Cerró sesión", "LOGIN_FAILED" to "PIN incorrecto",
    "ADMIN_CREATED" to "Creó el administrador", "SELLER_CREATED" to "Creó un vendedor",
    "PERMISSIONS_CHANGED" to "Cambió permisos", "AREAS_CHANGED" to "Cambió áreas de un vendedor",
    "PIN_RESET" to "Restableció un PIN", "PIN_CHANGED" to "Cambió su PIN", "USER_RENAMED" to "Renombró un usuario",
    "USER_ENABLED" to "Reactivó un vendedor", "USER_DISABLED" to "Desactivó un vendedor",
    "BIOMETRIC_ENABLED" to "Activó la huella", "BIOMETRIC_DISABLED" to "Desactivó la huella",
    "AREA_CHANGED" to "Cambió de área", "DOCUMENT_CANCELLED" to "Anuló un documento",
    "CURRENCY_ADDED" to "Añadió una moneda", "CURRENCY_UPDATED" to "Editó una moneda",
    "CURRENCY_ENABLED" to "Permitió una moneda", "CURRENCY_DISABLED" to "Retiró una moneda",
    "EXCHANGE_RATE_SET" to "Fijó una tasa de cambio", "TRANSFER_SURCHARGE_SET" to "Cambió el recargo por transferencia",
    "LOCATION_ADDED" to "Añadió una ubicación", "LOCATION_RENAMED" to "Renombró una ubicación",
    "CURRENCY_BOUGHT" to "Compró divisas",
    "UNIT_ADDED" to "Añadió una unidad", "UNIT_UPDATED" to "Editó una unidad", "UNIT_REMOVED" to "Quitó una unidad",
    "CATEGORY_ADDED" to "Añadió una categoría", "CATEGORY_RENAMED" to "Renombró una categoría", "CATEGORY_REMOVED" to "Quitó una categoría",
    "REASON_ADDED" to "Añadió un motivo de ajuste", "REASON_UPDATED" to "Editó un motivo de ajuste",
    "REASON_ENABLED" to "Activó un motivo de ajuste", "REASON_DISABLED" to "Desactivó un motivo de ajuste",
    "SETTING_CHANGED" to "Cambió la configuración", "NUMBERING_CHANGED" to "Cambió la numeración",
)

/** Historial de acciones: quién hizo qué y cuándo (últimas 200). */
@Composable
fun AuditScreen(db: ColmadoDatabase, onBack: () -> Unit) {
    val entries = remember { db.auditQueries.recent(200).executeAsList() }
    val names = remember { db.usersQueries.selectForLogin().executeAsList().associate { it.id to it.name } + db.usersQueries.selectSellers().executeAsList().associate { it.id to it.name } }
    AdminScaffold("Auditoría", onBack) {
        AdminCard {
            SectionTitle("Últimas acciones", "Este historial no se puede modificar ni borrar")
            if (entries.isEmpty()) Text("Sin registros.", color = Muted)
            entries.forEach { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(formatDateTime(e.at), color = Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(118.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            (names[e.user_id] ?: "—") + " · " + (actionLabels[e.action] ?: e.action),
                            color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        )
                        e.details?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}
