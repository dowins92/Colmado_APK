package com.example.colmado.ui.ventas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.CustomerEntry
import com.example.colmado.data.CustomerService
import com.example.colmado.data.PaymentLabels
import com.example.colmado.data.PaymentMethod
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.formatDateTime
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
import com.example.colmado.ui.almacen.Danger
import com.example.colmado.ui.almacen.Muted
import com.example.colmado.ui.almacen.Success
import com.example.colmado.ui.almacen.parseCents
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money

/** Área de Venta → Clientes: registro, lo que deben (fiado), abonos e historial de compras. */
@Composable
fun CustomersScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val customers = remember { CustomerService(db, deviceCode) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) } // id o "new"
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyDebtors by rememberSaveable { mutableStateOf(false) }

    selected?.let { id ->
        PlatformBackHandler { selected = null; version++ }
        CustomerDetail(id, customers, session, db, onDone = { msg -> selected = null; notice = msg?.let { it to false }; version++ }) { newId -> selected = newId }
        return
    }

    val all = remember(version) { customers.balances() }
    VentasScaffold("Clientes", onBack) {
        notice?.let { Notice(it.first, it.second) }
        val debt = all.sumOf { maxOf(0, it.debtCents) }
        AdminCard {
            Text("Fiado por cobrar", color = Muted, fontSize = 13.sp)
            Text(debt.money(), color = if (debt > 0) Danger else Success, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Text("${all.count { it.debtCents > 0 }} de ${all.size} clientes deben", color = Muted, fontSize = 13.sp)
        }
        ActionButton("+ Nuevo cliente", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) { notice = null; selected = "new" }
        Field("Buscar cliente", query, { query = it.take(40) })
        ChoiceRow(null) {
            Choice("Todos", !onlyDebtors, ColmadoColors.Blue) { onlyDebtors = false }
            Choice("Deben", onlyDebtors, ColmadoColors.Blue) { onlyDebtors = true }
        }
        val q = query.trim()
        val shown = all.filter { (!onlyDebtors || it.debtCents > 0) && (q.isEmpty() || it.party.name.contains(q, true) || (it.party.phone ?: "").contains(q)) }
        if (all.isEmpty()) Text("Aún no hay clientes. También se crean al fiar en el Mostrador.", color = Muted)
        else if (shown.isEmpty()) Text("Ningún cliente coincide.", color = Muted)
        shown.forEach { b ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { notice = null; selected = b.party.id }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(b.party.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    b.party.phone?.let { Text(it, color = Muted, fontSize = 12.sp) }
                }
                if (b.debtCents > 0) Column(horizontalAlignment = Alignment.End) {
                    Text("Debe", color = Muted, fontSize = 11.sp)
                    Text(b.debtCents.money(), color = Danger, fontWeight = FontWeight.ExtraBold)
                } else Text("Al día", color = Success, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CustomerDetail(
    id: String, customers: CustomerService, session: Session, db: ColmadoDatabase,
    onDone: (String?) -> Unit, onCreated: (String) -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    val balance = remember(version) { if (id == "new") null else customers.balance(id) }
    val party = balance?.party
    var name by remember(party?.id) { mutableStateOf(party?.name ?: "") }
    var phone by remember(party?.id) { mutableStateOf(party?.phone ?: "") }
    var notes by remember(party?.id) { mutableStateOf(party?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var editing by remember(party?.id) { mutableStateOf(party == null) }
    var paying by remember { mutableStateOf(false) }
    var toCancel by remember { mutableStateOf<CustomerEntry?>(null) }
    val readOnly = LocalLicenseAccess.current.readOnly
    val share = rememberShareText("Enviar estado de cuenta")
    // El abono entra en la caja del área donde se cobra
    val areaId = remember { session.location?.id ?: db.locationsQueries.selectByKind("SALES_AREA").executeAsList().firstOrNull()?.id }

    VentasScaffold(party?.name ?: "Nuevo cliente", onBack = { onDone(null) }) {
        notice?.let { Notice(it, false) }
        if (balance != null) AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (balance.debtCents > 0) "Debe" else "Está al día", color = Muted, fontSize = 13.sp)
                    Text(maxOf(0, balance.debtCents).money(), color = if (balance.debtCents > 0) Danger else Success, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Fiado: ${balance.creditCents.money()}", color = Muted, fontSize = 12.sp)
                    Text("Abonado: ${balance.paidCents.money()}", color = Muted, fontSize = 12.sp)
                }
            }
            if (balance.debtCents > 0 && !readOnly) ActionButton("Registrar abono", Modifier.fillMaxWidth(), color = Success) { notice = null; paying = true }
        }
        if (editing) AdminCard {
            Field("Nombre", name, { name = it.take(60); error = null }, capitalize = true)
            Field("Teléfono", phone, { phone = it.filter { c -> c.isDigit() || c in "+ -" }.take(20) }, keyboard = KeyboardType.Phone)
            Field("Notas (dirección, de confianza…)", notes, { notes = it.take(200) })
            Notice(error, true)
            ActionButton(if (party == null) "Crear cliente" else "Guardar", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = name.isNotBlank()) {
                if (party == null) customers.add(name, phone, notes, session.user.id).fold({ onCreated(it) }, { error = it.message })
                else customers.update(party.id, name, phone, notes, session.user.id).let {
                    if (it == null) { editing = false; notice = "Cliente guardado"; version++ } else error = it
                }
            }
        } else if (party != null) AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(party.phone ?: "Sin teléfono", color = ColmadoColors.NavyText)
                    party.notes?.let { Text(it, color = Muted, fontSize = 13.sp) }
                }
                TextLink("Editar") { editing = true }
            }
        }
        if (party != null && balance != null) {
            val history = remember(version) { customers.history(party.id) }
            AdminCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionTitle("Cuenta") }
                    if (history.isNotEmpty()) TextLink("Compartir") { share(statement(party.name, balance.debtCents, history)) }
                }
                if (history.isEmpty()) Text("Todavía no ha comprado.", color = Muted)
                history.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = session.isAdmin && e.paymentId != null && !e.cancelled) { toCancel = e }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.title, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold,
                                textDecoration = if (e.cancelled) TextDecoration.LineThrough else null)
                            Text("${formatDateTime(e.at)} · ${if (e.cancelled) "Anulado" else e.detail}", color = Muted, fontSize = 12.sp)
                        }
                        val (text, color) = when {
                            e.cancelled -> e.amountCents.money() to Muted
                            e.debtDeltaCents > 0 -> "+" + e.debtDeltaCents.money() to Danger
                            e.debtDeltaCents < 0 -> "-" + (-e.debtDeltaCents).money() to Success
                            else -> e.amountCents.money() to ColmadoColors.NavyText
                        }
                        Text(text, color = color, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (session.isAdmin) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextLink("Quitar de la lista", Danger) {
                    customers.remove(party.id, session.user.id)?.let { notice = it } ?: onDone("«${party.name}» quitado")
                }
            }
        }
    }

    if (paying && balance != null) PayDialog(
        name = balance.party.name, debtCents = balance.debtCents,
        onDismiss = { paying = false },
    ) { cents, method, note, code, phone ->
        customers.pay(balance.party.id, cents, method, areaId, note, session.user.id, transferCode = code, payerPhone = phone).fold(
            { paying = false; notice = "Abono de ${cents.money()} registrado"; version++; null },
            { it.message },
        )
    }
    toCancel?.let { e ->
        AlertDialog(
            onDismissRequest = { toCancel = null },
            containerColor = Color.White,
            title = { Text("¿Anular este abono?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
            text = { Text("${e.amountCents.money()} del ${formatDateTime(e.at)}. La deuda vuelve a subir en esa cantidad.", color = ColmadoColors.NavyText) },
            confirmButton = {
                TextButton(onClick = {
                    notice = customers.cancelPayment(e.paymentId!!, session.user.id) ?: "Abono anulado"
                    toCancel = null; version++
                }) { Text("Anular", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { toCancel = null }) { Text("No") } },
        )
    }
}

/** Diálogo de abono: cuánto paga y cómo. Devuelve el error, o null si se registró. */
@Composable
private fun PayDialog(
    name: String, debtCents: Long, onDismiss: () -> Unit,
    onPay: (Long, PaymentMethod, String?, String?, String?) -> String?,
) {
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var note by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Abono de $name", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text("Debe ${debtCents.money()}", color = Danger, fontWeight = FontWeight.Bold)
                Field("Cuánto paga", amount, { amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10); error = null }, keyboard = KeyboardType.Decimal)
                ChoiceRow(null) {
                    Choice("Todo", parseCents(amount) == debtCents, ColmadoColors.Blue) { amount = "${debtCents / 100}.${(debtCents % 100).toString().padStart(2, '0')}" }
                }
                ChoiceRow("Cómo paga") {
                    listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER, PaymentMethod.CARD).forEach { m ->
                        Choice(PaymentLabels.of(m.name), method == m, ColmadoColors.Blue) { method = m }
                    }
                }
                if (method == PaymentMethod.TRANSFER) {
                    // Obligatorio: lo que la aplicación del banco le dio a quien transfirió
                    Field("Código de la transferencia (opcional)", code, { code = it.filter { c -> c.isLetterOrDigit() || c == '-' }.take(40).uppercase(); error = null })
                    Field("Teléfono de quien transfirió (opcional)", phone, { phone = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(14); error = null }, keyboard = KeyboardType.Phone)
                }
                Field("Nota (opcional)", note, { note = it.take(80) })
                if (method == PaymentMethod.CASH) Text("El efectivo entra en la caja abierta del área.", color = Muted, fontSize = 12.sp)
                Notice(error, true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = parseCents(amount)
                error = if (cents == null || cents <= 0) "Indica cuánto paga"
                else if (method == PaymentMethod.TRANSFER) onPay(cents, method, note, code, phone)
                else onPay(cents, method, note, null, null)
            }) { Text("Registrar abono", color = Success, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private fun statement(name: String, debtCents: Long, history: List<CustomerEntry>): String = buildString {
    appendLine("Estado de cuenta: $name")
    appendLine(if (debtCents > 0) "Debe: ${debtCents.money()}" else "Está al día")
    appendLine()
    history.filter { !it.cancelled && it.debtDeltaCents != 0L }.take(30).forEach { e ->
        val sign = if (e.debtDeltaCents > 0) "+" else "-"
        appendLine("${formatDateTime(e.at)}  ${e.title}  $sign${kotlin.math.abs(e.debtDeltaCents).money()}")
    }
}
