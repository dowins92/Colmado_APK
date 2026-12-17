package com.example.colmado.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.PayDeduction
import com.example.colmado.data.Percent
import com.example.colmado.data.Quantities
import com.example.colmado.data.StaffInput
import com.example.colmado.data.StaffService
import com.example.colmado.data.export.PayrollExport
import com.example.colmado.data.export.PayrollRow
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.rememberFileExporter
import com.example.colmado.session.Session
import com.example.colmado.ui.almacen.Choice
import com.example.colmado.ui.almacen.ChoiceRow
import com.example.colmado.ui.almacen.parseCents
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money

private enum class StaffTab(val label: String) { People("Personal"), Charges("Faltantes"), Advances("Anticipos"), Payrolls("Nóminas"), Settings("Ajustes") }

private fun Long.plainMoney(): String = "${this / 100}" + (this % 100).let { if (it == 0L) "" else "." + it.toString().padStart(2, '0') }

/**
 * Administración › Personal y nómina: fichas con la forma de pago de cada uno, faltantes
 * (responsabilidad material), anticipos, nóminas por período y los descuentos legales configurables.
 */
@Composable
fun StaffScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val staff = remember { StaffService(db, deviceCode) }
    var tab by rememberSaveable { mutableStateOf(StaffTab.People) }
    var version by remember { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }   // id del usuario
    var payrollOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val dataVersion = com.example.colmado.data.rememberDataVersion()

    editing?.let { userId ->
        PlatformBackHandler { editing = null }
        StaffEditor(staff, userId, session, onDone = { msg -> editing = null; notice = msg?.let { it to false }; version++ })
        return
    }
    payrollOpen?.let { id ->
        PlatformBackHandler { payrollOpen = null }
        PayrollDetail(staff, id, session, onBack = { payrollOpen = null; version++ })
        return
    }

    AdminScaffold("Personal y nómina", onBack) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StaffTab.entries.forEach { t -> Choice(t.label, tab == t, ColmadoColors.Blue) { tab = t; notice = null } }
        }
        notice?.let { Notice(it.first, it.second) }
        val v = version + dataVersion.toInt()
        when (tab) {
            StaffTab.People -> PeopleTab(staff, v) { editing = it }
            StaffTab.Charges -> ChargesTab(staff, session, v, { notice = it; version++ })
            StaffTab.Advances -> AdvancesTab(staff, db, session, v, { notice = it; version++ })
            StaffTab.Payrolls -> PayrollsTab(staff, session, v, onOpen = { payrollOpen = it }, onNotice = { notice = it; version++ })
            StaffTab.Settings -> PayrollSettingsTab(staff, session, v) { notice = it; version++ }
        }
    }
}

// ---------------------------------------------------------------------- Personal

@Composable
private fun PeopleTab(staff: StaffService, version: Int, onOpen: (String) -> Unit) {
    val members = remember(version) { staff.members() }
    val pending = remember(version) {
        staff.charges().filter { it.status == "PENDING" }.groupBy { it.user_id }.mapValues { (_, l) -> l.sumOf { it.remaining_cents } }
    }
    Text("Toca a una persona para crear o cambiar su ficha y su forma de pago. En la nómina entran quienes tienen la ficha activa.", color = Muted, fontSize = 13.sp)
    members.forEach { m ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { onOpen(m.user.id) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(m.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                val role = when (m.user.role) { "ADMIN" -> "Administrador"; "PRODUCER" -> "Elaborador"; else -> "Vendedor" }
                Text(
                    listOfNotNull(m.profile?.job_title ?: role, m.profile?.let { staff.payText(it) } ?: "Sin ficha de personal").joinToString(" · "),
                    color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                pending[m.user.id]?.let { Text("Faltantes por descontar: ${it.money()}", color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
            val active = m.profile?.active == 1L
            Text(
                if (m.profile == null) "Crear ficha" else if (active) "Activo" else "Inactivo",
                color = if (active) Success else Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun StaffEditor(staff: StaffService, userId: String, session: Session, onDone: (String?) -> Unit) {
    val member = remember { staff.members().firstOrNull { it.user.id == userId } } ?: run { onDone(null); return }
    val p = member.profile
    var fullName by remember { mutableStateOf(p?.full_name ?: member.user.name) }
    var idCard by remember { mutableStateOf(p?.id_card ?: "") }
    var phone by remember { mutableStateOf(p?.phone ?: "") }
    var job by remember { mutableStateOf(p?.job_title ?: "") }
    var hired by remember { mutableStateOf(p?.hired_on ?: "") }
    var left by remember { mutableStateOf(p?.left_on ?: "") }
    var account by remember { mutableStateOf(p?.pay_account ?: "") }
    var monthly by remember { mutableStateOf(p?.monthly_cents?.takeIf { it > 0 }?.plainMoney() ?: "") }
    var perShift by remember { mutableStateOf(p?.per_shift_cents?.takeIf { it > 0 }?.plainMoney() ?: "") }
    var perHour by remember { mutableStateOf(p?.per_hour_cents?.takeIf { it > 0 }?.plainMoney() ?: "") }
    var pct by remember { mutableStateOf(p?.commission_bp?.takeIf { it > 0 }?.let { Percent.format(it).removeSuffix(" %") } ?: "") }
    var base by remember { mutableStateOf(p?.commission_base ?: "SHIFT_SALES") }
    var active by remember { mutableStateOf(p?.active != 0L) }
    var notes by remember { mutableStateOf(p?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    fun money(t: String) = if (t.isBlank()) 0L else parseCents(t)
    val moneyField = { s: String -> s.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10) }

    AdminScaffold("Ficha de ${member.user.name}", onBack = { onDone(null) }) {
        AdminCard {
            SectionTitle("Datos")
            Field("Nombre completo", fullName, { fullName = it }, capitalize = true)
            Field("Carné de identidad", idCard, { idCard = it.filter { c -> c.isDigit() }.take(11) }, keyboard = KeyboardType.Number)
            Field("Teléfono", phone, { phone = it.take(20) }, keyboard = KeyboardType.Phone)
            Field("Cargo", job, { job = it.take(40) }, capitalize = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Alta (AAAA-MM-DD)", hired, { hired = it.take(10) }, Modifier.weight(1f))
                Field("Baja (AAAA-MM-DD)", left, { left = it.take(10) }, Modifier.weight(1f))
            }
            Field("Tarjeta o cuenta para pagarle", account, { account = it.take(40) })
        }
        AdminCard {
            SectionTitle("Forma de pago", "Se combinan: deja en blanco lo que no use. Ejemplo: un fijo por turno más un porciento.")
            Field("Fijo al mes", monthly, { monthly = moneyField(it) }, keyboard = KeyboardType.Decimal)
            Field("Por cada turno trabajado", perShift, { perShift = moneyField(it) }, keyboard = KeyboardType.Decimal)
            Field("Por hora (con la entrada y salida)", perHour, { perHour = moneyField(it) }, keyboard = KeyboardType.Decimal)
            Field("Porciento de las ventas (%)", pct, { pct = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6) }, keyboard = KeyboardType.Decimal)
            ChoiceRow("Porciento sobre") {
                Choice("Las ventas de sus turnos", base == "SHIFT_SALES", ColmadoColors.Blue) { base = "SHIFT_SALES" }
                Choice("Lo que vendió él", base == "OWN_SALES", ColmadoColors.Blue) { base = "OWN_SALES" }
            }
            ChoiceRow("Estado") {
                Choice("Activo (entra en la nómina)", active, Success) { active = true }
                Choice("Inactivo", !active, Muted) { active = false }
            }
            Field("Notas", notes, { notes = it.take(120) })
        }
        // Asistencia: entrada y salida (para quien no maneja caja; los turnos de caja cuentan solos)
        AdminCard {
            val open = remember(tick) { staff.openAttendance(userId) }
            SectionTitle("Asistencia", if (open != null) "Dentro desde ${formatDateTime(open.check_in)}" else "Los turnos de caja cuentan solos; la entrada y salida dan las horas.")
            ActionButton(if (open != null) "Marcar salida" else "Marcar entrada", Modifier.fillMaxWidth(), color = if (open != null) Danger else Success) {
                error = staff.toggleAttendance(userId, session.location?.id); tick++
            }
        }
        Notice(error, error?.startsWith("Entrada") != true && error?.startsWith("Salida") != true)
        ActionButton("Guardar ficha", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
            val m = money(monthly); val s = money(perShift); val h = money(perHour)
            val bp = if (pct.isBlank()) 0L else Percent.parse(pct)
            if (m == null || s == null || h == null) { error = "Revisa los importes"; return@ActionButton }
            if (bp == null) { error = "El porciento no es válido (por ejemplo, 3 o 2,5)"; return@ActionButton }
            val input = StaffInput(fullName, idCard, phone, job, hired, left, account, m, s, h, bp, base, active, notes)
            error = staff.saveProfile(userId, input, session.user.id)
            if (error == null) onDone("Ficha de ${fullName.ifBlank { member.user.name }} guardada: ${staff.payText(input)}")
        }
    }
}

// ---------------------------------------------------------------------- Faltantes

@Composable
private fun ChargesTab(staff: StaffService, session: Session, version: Int, onNotice: (Pair<String, Boolean>) -> Unit) {
    val charges = remember(version) { staff.charges() }
    val members = remember(version) { staff.members() }
    var adding by remember { mutableStateOf(false) }
    var onlyPending by rememberSaveable { mutableStateOf(true) }
    AdminCard {
        SectionTitle("Responsabilidad material", "Faltantes cargados al personal: se descuentan del salario en la nómina. Los de caja se aplican al cerrar la caja.")
        ActionButton("+ Cargar un faltante", Modifier.fillMaxWidth(), color = Danger) { adding = true }
    }
    ChoiceRow(null) {
        Choice("Pendientes", onlyPending, ColmadoColors.Blue) { onlyPending = true }
        Choice("Todos", !onlyPending, ColmadoColors.Blue) { onlyPending = false }
    }
    val shown = charges.filter { !onlyPending || it.status == "PENDING" }
    if (shown.isEmpty()) Text(if (onlyPending) "No hay faltantes pendientes." else "Todavía no hay faltantes.", color = Muted)
    shown.forEach { c ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(staff.userName(c.user_id), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text(c.description ?: when (c.kind) { "CASH_SHORTAGE" -> "Faltante de caja"; "STOCK_SHORTAGE" -> "Faltante de mercancía"; else -> "Otro" }, color = Muted, fontSize = 12.sp)
                    Text(formatDateTime(c.created_at) + " · " + when (c.status) {
                        "PENDING" -> if (c.remaining_cents < c.amount_cents) "quedan ${c.remaining_cents.money()}" else "pendiente"
                        "DEDUCTED" -> "descontado en nómina"
                        else -> "perdonado"
                    }, color = Muted, fontSize = 12.sp)
                }
                Text(c.amount_cents.money(), color = Danger, fontWeight = FontWeight.ExtraBold)
            }
            if (c.status == "PENDING") TextLink("Perdonar lo pendiente", Muted) {
                onNotice((staff.forgiveCharge(c.id, session.user.id) ?: "Faltante perdonado") to false)
            }
        }
    }
    if (adding) {
        var who by remember { mutableStateOf(members.firstOrNull { it.profile?.active == 1L }?.user?.id) }
        var kind by remember { mutableStateOf("STOCK_SHORTAGE") }
        var amount by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { adding = false },
            containerColor = Color.White,
            title = { Text("Cargar un faltante", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceRow("Trabajador") { members.forEach { m -> Choice(m.name, who == m.user.id, ColmadoColors.Blue) { who = m.user.id } } }
                    ChoiceRow("Tipo") {
                        Choice("Mercancía", kind == "STOCK_SHORTAGE", ColmadoColors.Blue) { kind = "STOCK_SHORTAGE" }
                        Choice("Caja", kind == "CASH_SHORTAGE", ColmadoColors.Blue) { kind = "CASH_SHORTAGE" }
                        Choice("Otro", kind == "OTHER", ColmadoColors.Blue) { kind = "OTHER" }
                    }
                    Field("Importe", amount, { amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10) }, keyboard = KeyboardType.Decimal)
                    Field("Descripción (p. ej. conteo del 12/12)", desc, { desc = it.take(120) })
                    err?.let { Text(it, color = Danger, fontSize = 13.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cents = parseCents(amount)
                    val w = who
                    err = when {
                        w == null -> "Elige al trabajador"
                        cents == null || cents <= 0 -> "Indica el importe"
                        else -> staff.addCharge(w, kind, cents, desc, session.user.id)
                    }
                    if (err == null) { adding = false; onNotice("Faltante de ${cents!!.money()} cargado a ${staff.userName(w!!)}" to false) }
                }) { Text("Cargar", color = Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancelar") } },
        )
    }
}

// ---------------------------------------------------------------------- Anticipos

@Composable
private fun AdvancesTab(staff: StaffService, db: ColmadoDatabase, session: Session, version: Int, onNotice: (Pair<String, Boolean>) -> Unit) {
    val advances = remember(version) { staff.advances() }
    val members = remember(version) { staff.members() }
    val areas = remember { db.locationsQueries.selectByKind("SALES_AREA").executeAsList() }
    var adding by remember { mutableStateOf(false) }
    AdminCard {
        SectionTitle("Anticipos", "Adelantos de salario: se descuentan en la siguiente nómina. Si se pagan con el efectivo de una caja, salen de su arqueo.")
        ActionButton("+ Dar un anticipo", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) { adding = true }
    }
    if (advances.isEmpty()) Text("Todavía no hay anticipos.", color = Muted)
    advances.forEach { a ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(staff.userName(a.user_id), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                Text(
                    formatDateTime(a.created_at) + " · " + when (a.method) { "CASH" -> "efectivo" + if (a.cash_session_id != null) " de la caja" else ""; "TRANSFER" -> "transferencia"; else -> "otro" } +
                        " · " + when (a.status) { "PENDING" -> if (a.remaining_cents < a.amount_cents) "quedan ${a.remaining_cents.money()}" else "por descontar"; "DEDUCTED" -> "descontado"; else -> "anulado" },
                    color = Muted, fontSize = 12.sp,
                )
                a.notes?.let { Text(it, color = Muted, fontSize = 12.sp) }
                if (a.status == "PENDING" && a.remaining_cents == a.amount_cents) TextLink("Anular", Danger) {
                    onNotice((staff.cancelAdvance(a.id, session.user.id) ?: "Anticipo anulado") to false)
                }
            }
            Text(a.amount_cents.money(), color = if (a.status == "CANCELLED") Muted else ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
        }
    }
    if (adding) {
        var who by remember { mutableStateOf(members.firstOrNull { it.profile?.active == 1L }?.user?.id) }
        var amount by remember { mutableStateOf("") }
        var method by remember { mutableStateOf("CASH") }
        var area by remember { mutableStateOf(session.location?.id ?: areas.firstOrNull()?.id) }
        var notes by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { adding = false },
            containerColor = Color.White,
            title = { Text("Dar un anticipo", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceRow("Trabajador") { members.forEach { m -> Choice(m.name, who == m.user.id, ColmadoColors.Blue) { who = m.user.id } } }
                    Field("Importe", amount, { amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10) }, keyboard = KeyboardType.Decimal)
                    ChoiceRow("Se paga con") {
                        Choice("Efectivo de la caja", method == "CASH", ColmadoColors.Blue) { method = "CASH" }
                        Choice("Transferencia", method == "TRANSFER", ColmadoColors.Blue) { method = "TRANSFER" }
                        Choice("Otro", method == "OTHER", ColmadoColors.Blue) { method = "OTHER" }
                    }
                    if (method == "CASH" && areas.size > 1) ChoiceRow("Caja del área") { areas.forEach { a -> Choice(a.name, area == a.id, ColmadoColors.Blue) { area = a.id } } }
                    Field("Nota (opcional)", notes, { notes = it.take(120) })
                    err?.let { Text(it, color = Danger, fontSize = 13.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cents = parseCents(amount)
                    val w = who
                    err = when {
                        w == null -> "Elige al trabajador"
                        cents == null || cents <= 0 -> "Indica el importe"
                        else -> staff.addAdvance(w, cents, method, if (method == "CASH") area else null, notes, session.user.id)
                    }
                    if (err == null) { adding = false; onNotice("Anticipo de ${cents!!.money()} a ${staff.userName(w!!)}" to false) }
                }) { Text("Dar anticipo", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancelar") } },
        )
    }
}

// ---------------------------------------------------------------------- Nóminas

private fun statusLabel(s: String) = when (s) { "DRAFT" -> "Borrador"; "APPROVED" -> "Aprobada"; "PAID" -> "Pagada"; else -> "Cancelada" }
private fun statusColor(s: String) = when (s) { "DRAFT" -> Color(0xFFE08A00); "APPROVED" -> ColmadoColors.Blue; "PAID" -> Success; else -> Muted }

@Composable
private fun PayrollsTab(staff: StaffService, session: Session, version: Int, onOpen: (String) -> Unit, onNotice: (Pair<String, Boolean>) -> Unit) {
    val payrolls = remember(version) { staff.payrolls() }
    val kind = remember(version) { staff.periodKind() }
    val now = com.example.colmado.data.nowMillis()
    val current = staff.periodAround(now, kind)
    val previous = staff.periodAround(now, kind, -1)
    fun label(p: Pair<Long, Long>) = "${StaffService.shortDate(p.first)} al ${StaffService.shortDate(p.second - 1)}"
    AdminCard {
        SectionTitle("Nueva nómina", "Se calcula con la ficha de cada persona activa: turnos, horas, ventas, anticipos y faltantes del período.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Período anterior", Modifier.weight(1f), color = ColmadoColors.Blue) {
                staff.createDraft(previous.first, previous.second, session.user.id).fold({ onOpen(it) }, { onNotice((it.message ?: "No se pudo crear") to true) })
            }
            ActionButton("Período actual", Modifier.weight(1f), color = ColmadoColors.Blue) {
                staff.createDraft(current.first, current.second, session.user.id).fold({ onOpen(it) }, { onNotice((it.message ?: "No se pudo crear") to true) })
            }
        }
        Text("Anterior: ${label(previous)} · actual: ${label(current)}. El período se cambia en Ajustes.", color = Muted, fontSize = 12.sp)
    }
    if (payrolls.isEmpty()) Text("Todavía no hay nóminas.", color = Muted)
    payrolls.forEach { p ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { onOpen(p.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${staff.number(p)} · ${StaffService.shortDate(p.period_from)} al ${StaffService.shortDate(p.period_to - 1)}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                Text(statusLabel(p.status), color = statusColor(p.status), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Text(p.net_cents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun PayrollDetail(staff: StaffService, id: String, session: Session, onBack: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    val p = remember(tick) { staff.payroll(id) } ?: run { onBack(); return }
    val lines = remember(tick) { staff.lines(id) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var confirmApprove by remember { mutableStateOf(false) }
    val exportFile = rememberFileExporter()
    val business = LocalLicenseAccess.current.license?.business
    val number = staff.number(p)
    fun rows() = lines.map { l -> PayrollRow(staff.userName(l.user_id), staff.profileOf(l.user_id)?.job_title, l, staff.legalOf(l)) }
    val draft = p.status == "DRAFT"

    AdminScaffold("Nómina $number", onBack) {
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${StaffService.shortDate(p.period_from)} al ${StaffService.shortDate(p.period_to - 1)}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Text(statusLabel(p.status), color = statusColor(p.status), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Neto a pagar", color = Muted, fontSize = 12.sp)
                    Text(p.net_cents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 22.sp)
                }
            }
            Text("Devengado ${p.gross_cents.money()} · descuentos ${p.deductions_cents.money()}", color = Muted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Excel", Modifier.weight(1f), color = Success) { exportFile(PayrollExport.xlsx(p, number, business, rows())) }
                ActionButton("PDF", Modifier.weight(1f), color = Danger) { exportFile(PayrollExport.pdf(p, number, business, rows())) }
            }
        }
        notice?.let { Notice(it.first, it.second) }
        if (lines.isEmpty()) Text("No hay personas en esta nómina.", color = Muted)
        lines.forEach { l ->
            AdminCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(staff.userName(l.user_id), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Text(l.net_cents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
                }
                Text("${l.shifts} turnos" + (if (l.hours_milli > 0) " · ${Quantities.format(l.hours_milli)} h" else "") + " · ventas ${l.sales_cents.money()}", color = Muted, fontSize = 12.sp)
                val parts = buildList {
                    if (l.fixed_cents > 0) add("Fijo" to l.fixed_cents)
                    if (l.shift_pay_cents > 0) add("Por turnos" to l.shift_pay_cents)
                    if (l.hour_pay_cents > 0) add("Por horas" to l.hour_pay_cents)
                    if (l.commission_cents > 0) add("Porciento" to l.commission_cents)
                    if (l.bonus_cents > 0) add("Bonificación" to l.bonus_cents)
                    add("Devengado" to l.gross_cents)
                    staff.legalOf(l).forEach { (n, c) -> add(n to -c) }
                    if (l.advances_cents > 0) add("Anticipos" to -l.advances_cents)
                    if (l.charges_cents > 0) add("Responsabilidad material" to -l.charges_cents)
                }
                parts.forEach { (label, cents) ->
                    Row {
                        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text((if (cents < 0) "-" else "") + kotlin.math.abs(cents).money(), color = if (cents < 0) Danger else ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (draft) {
                    var bonus by remember(l.id, tick) { mutableStateOf(l.bonus_cents.takeIf { it > 0 }?.plainMoney() ?: "") }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Bonificación", bonus, { bonus = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                        ActionButton("Aplicar", Modifier.width(100.dp), color = ColmadoColors.Blue) {
                            val cents = if (bonus.isBlank()) 0L else parseCents(bonus)
                            notice = if (cents == null) "La bonificación no es válida" to true else staff.setBonus(l.id, cents, null)?.let { it to true }
                            tick++
                        }
                    }
                }
                TextLink("Recibo de pago (PDF)") {
                    exportFile(PayrollExport.receipt(p, number, business, PayrollRow(staff.userName(l.user_id), staff.profileOf(l.user_id)?.job_title, l, staff.legalOf(l))))
                }
            }
        }
        when (p.status) {
            "DRAFT" -> {
                ActionButton("Recalcular", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
                    notice = (staff.recalculate(id) ?: "Recalculada con los últimos turnos, anticipos y faltantes") .let { it to (it != "Recalculada con los últimos turnos, anticipos y faltantes") }; tick++
                }
                ActionButton("Aprobar nómina", Modifier.fillMaxWidth(), color = Success) { confirmApprove = true }
                TextLink("Cancelar este borrador", Danger) { notice = (staff.cancel(id, session.user.id) ?: "Borrador cancelado").let { it to false }; tick++ }
            }
            "APPROVED" -> ActionButton("Marcar como pagada", Modifier.fillMaxWidth(), color = Success) {
                notice = (staff.markPaid(id, session.user.id) ?: "Nómina pagada").let { it to (it != "Nómina pagada") }; tick++
            }
        }
    }
    if (confirmApprove) AlertDialog(
        onDismissRequest = { confirmApprove = false },
        containerColor = Color.White,
        title = { Text("¿Aprobar la nómina?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = { Text("Se recalcula por última vez y se descuentan los anticipos y faltantes. Después ya no se puede cambiar.", color = ColmadoColors.NavyText) },
        confirmButton = {
            TextButton(onClick = {
                confirmApprove = false
                notice = (staff.approve(id, session.user.id) ?: "Nómina aprobada").let { it to (it != "Nómina aprobada") }; tick++
            }) { Text("Aprobar", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { confirmApprove = false }) { Text("Volver") } },
    )
}

// ---------------------------------------------------------------------- Ajustes de la nómina

@Composable
private fun PayrollSettingsTab(staff: StaffService, session: Session, version: Int, onNotice: (Pair<String, Boolean>) -> Unit) {
    var kind by remember(version) { mutableStateOf(staff.periodKind()) }
    val rows = remember(version) { mutableStateListOf<Pair<String, String>>().apply { addAll(staff.deductions().map { it.name to Percent.format(it.bp).removeSuffix(" %") }) } }
    AdminCard {
        SectionTitle("Período de la nómina")
        ChoiceRow(null) {
            listOf("WEEKLY" to "Semanal", "BIWEEKLY" to "Quincenal", "MONTHLY" to "Mensual").forEach { (k, label) ->
                Choice(label, kind == k, ColmadoColors.Blue) { kind = k; staff.setPeriodKind(k, session.user.id); onNotice("Período de la nómina: ${label.lowercase()}" to false) }
            }
        }
    }
    AdminCard {
        SectionTitle("Descuentos legales", "Porcientos que se descuentan del devengado de cada persona (seguridad social, impuesto…). Pon los que te indique tu contador.")
        rows.forEachIndexed { i, (name, pct) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Nombre", name, { rows[i] = it.take(40) to pct }, Modifier.weight(1f))
                Field("%", pct, { rows[i] = name to it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6) }, Modifier.width(90.dp), keyboard = KeyboardType.Decimal)
                Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable { rows.removeAt(i) }.padding(8.dp)) { Text("✕", color = Danger, fontWeight = FontWeight.Bold) }
            }
        }
        if (rows.isEmpty()) Text("Sin descuentos legales.", color = Muted, fontSize = 13.sp)
        TextLink("+ Añadir descuento") { rows.add("" to "") }
        ActionButton("Guardar descuentos", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
            val parsed = rows.map { (n, p) -> PayDeduction(n.trim(), Percent.parse(p) ?: -1) }
            onNotice(
                if (parsed.any { it.bp < 0 }) "Revisa los porcientos (por ejemplo, 5 o 2,5)" to true
                else (staff.setDeductions(parsed, session.user.id)?.let { it to true } ?: ("Descuentos guardados" to false)),
            )
        }
    }
}
