package com.example.colmado.data

import com.example.colmado.db.App_user
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Payroll
import com.example.colmado.db.Payroll_line
import com.example.colmado.db.Staff_profile

/** Un descuento legal de la nómina (seguridad social, impuesto…): nombre y porciento del devengado. */
data class PayDeduction(val name: String, val bp: Long)

/** Datos de la ficha de un trabajador (la forma de pago se combina: cada parte puede ser 0). */
data class StaffInput(
    val fullName: String?,
    val idCard: String?,
    val phone: String?,
    val jobTitle: String?,
    val hiredOn: String?,
    val leftOn: String?,
    val payAccount: String?,
    val monthlyCents: Long,
    val perShiftCents: Long,
    val perHourCents: Long,
    val commissionBp: Long,
    /** «SHIFT_SALES»: porciento de lo vendido en los turnos en que trabajó; «OWN_SALES»: de lo que vendió él. */
    val commissionBase: String,
    val active: Boolean,
    val notes: String?,
)

/** Un usuario del negocio con su ficha de personal (si la tiene). */
data class StaffMember(val user: App_user, val profile: Staff_profile?) {
    val name: String get() = profile?.full_name?.takeIf { it.isNotBlank() } ?: user.name
}

/** Lo que le corresponde a una persona en un período, antes de guardarlo en la nómina. */
data class PayCalc(
    val userId: String,
    val shifts: Int,
    val hoursMilli: Long,
    val salesCents: Long,
    val fixedCents: Long,
    val shiftPayCents: Long,
    val hourPayCents: Long,
    val commissionCents: Long,
    val bonusCents: Long,
    val legal: List<Pair<String, Long>>,
    val advancesCents: Long,
    val chargesCents: Long,
) {
    val grossCents: Long get() = fixedCents + shiftPayCents + hourPayCents + commissionCents + bonusCents
    val legalCents: Long get() = legal.sumOf { it.second }
    val netCents: Long get() = grossCents - legalCents - advancesCents - chargesCents
}

/**
 * Personal y nómina: fichas con la forma de pago de cada negocio, asistencia, responsabilidad
 * material (faltantes que se descuentan del salario), anticipos y nóminas por período.
 *
 * La nómina de una persona = fijo mensual (prorrateado al período) + pago por turno × turnos
 * trabajados + pago por hora × horas + porciento de ventas + bonificación − descuentos legales
 * (configurables) − anticipos − faltantes. Lo pendiente que no cabe en el neto queda para la siguiente.
 */
class StaffService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val q get() = db.staffQueries

    // ------------------------------------------------------------------ Ajustes de la nómina

    /** Descuentos legales configurados (se guardan como «Nombre=centésimas» por línea). */
    fun deductions(): List<PayDeduction> =
        db.settingsQueries.get(KEY_DEDUCTIONS).executeAsOneOrNull().orEmpty().lines().mapNotNull { line ->
            val i = line.lastIndexOf('=')
            if (i <= 0) null else line.substring(i + 1).toLongOrNull()?.let { PayDeduction(line.substring(0, i).trim(), it) }
        }

    fun setDeductions(list: List<PayDeduction>, userId: String): String? {
        if (list.any { it.name.isBlank() }) return "Cada descuento necesita un nombre"
        if (list.any { it.bp < 0 || it.bp > 10_000 }) return "Cada porciento debe estar entre 0 y 100"
        val text = list.joinToString("\n") { "${it.name.trim().replace("=", "-")}=${it.bp}" }
        db.transaction {
            db.settingsQueries.put(KEY_DEDUCTIONS, text, clock())
            audit(userId, "PAYROLL_DEDUCTIONS_SET", "setting", KEY_DEDUCTIONS, list.joinToString(", ") { "${it.name} ${Percent.format(it.bp)}" })
        }
        return null
    }

    /** Período habitual de la nómina: WEEKLY, BIWEEKLY o MONTHLY. */
    fun periodKind(): String = db.settingsQueries.get(KEY_PERIOD).executeAsOneOrNull()?.takeIf { it in PERIODS } ?: "MONTHLY"

    fun setPeriodKind(kind: String, userId: String) {
        if (kind !in PERIODS) return
        db.settingsQueries.put(KEY_PERIOD, kind, clock())
        audit(userId, "PAYROLL_PERIOD_SET", "setting", KEY_PERIOD, kind)
    }

    // ------------------------------------------------------------------ Fichas

    fun members(): List<StaffMember> {
        val profiles = q.profiles().executeAsList().associateBy { it.user_id }
        return q.staffUsers().executeAsList()
            .map { StaffMember(it, profiles[it.id]) }
            .sortedWith(compareBy({ it.profile?.active != 1L }, { it.name.lowercase() }))
    }

    fun profileOf(userId: String): Staff_profile? = q.profileOfUser(userId).executeAsOneOrNull()

    fun saveProfile(userId: String, input: StaffInput, adminId: String): String? {
        if (listOf(input.monthlyCents, input.perShiftCents, input.perHourCents).any { it < 0 }) return "Los importes no pueden ser negativos"
        if (input.commissionBp < 0 || input.commissionBp > 10_000) return "El porciento debe estar entre 0 y 100"
        if (input.commissionBase !in setOf("SHIFT_SALES", "OWN_SALES")) return "Base del porciento no válida"
        val now = clock()
        fun t(s: String?) = s?.trim()?.ifBlank { null }
        db.transaction {
            val current = profileOf(userId)
            if (current == null) {
                q.insertProfile(
                    newId(), userId, t(input.fullName), t(input.idCard), t(input.phone), t(input.jobTitle), t(input.hiredOn), t(input.leftOn), t(input.payAccount),
                    input.monthlyCents, input.perShiftCents, input.perHourCents, input.commissionBp, input.commissionBase, if (input.active) 1 else 0, t(input.notes),
                    now, now, deviceCode,
                )
            } else {
                q.updateProfile(
                    t(input.fullName), t(input.idCard), t(input.phone), t(input.jobTitle), t(input.hiredOn), t(input.leftOn), t(input.payAccount),
                    input.monthlyCents, input.perShiftCents, input.perHourCents, input.commissionBp, input.commissionBase, if (input.active) 1 else 0, t(input.notes),
                    now, current.id,
                )
            }
            audit(adminId, "STAFF_PROFILE_SAVED", "staff_profile", userId, payText(input))
        }
        return null
    }

    /** «$500 por turno + 3 % de las ventas del turno». */
    fun payText(p: StaffInput): String = listOfNotNull(
        p.monthlyCents.takeIf { it > 0 }?.let { "${it.moneyText()} al mes" },
        p.perShiftCents.takeIf { it > 0 }?.let { "${it.moneyText()} por turno" },
        p.perHourCents.takeIf { it > 0 }?.let { "${it.moneyText()} por hora" },
        p.commissionBp.takeIf { it > 0 }?.let { "${Percent.format(it)} de " + if (p.commissionBase == "OWN_SALES") "sus ventas" else "las ventas del turno" },
    ).joinToString(" + ").ifEmpty { "Sin forma de pago" }

    fun payText(p: Staff_profile): String = payText(inputOf(p))

    fun inputOf(p: Staff_profile) = StaffInput(
        p.full_name, p.id_card, p.phone, p.job_title, p.hired_on, p.left_on, p.pay_account,
        p.monthly_cents, p.per_shift_cents, p.per_hour_cents, p.commission_bp, p.commission_base, p.active == 1L, p.notes,
    )

    // ------------------------------------------------------------------ Asistencia (entrada y salida con PIN)

    fun openAttendance(userId: String) = q.openAttendance(userId).executeAsOneOrNull()

    /** Marca la entrada o, si ya estaba dentro, la salida. Devuelve el texto para mostrar. */
    fun toggleAttendance(userId: String, locationId: String?): String {
        val now = clock()
        val open = openAttendance(userId)
        return if (open == null) {
            q.insertAttendance(newId(), userId, locationId, now, now, now, deviceCode)
            "Entrada registrada"
        } else {
            q.closeAttendance(now, open.id)
            "Salida registrada: ${Quantities.format((now - open.check_in) * Qty.ONE / HOUR)} h"
        }
    }

    fun attendance(userId: String, from: Long, to: Long) = q.attendanceBetween(userId, from, to).executeAsList()

    // ------------------------------------------------------------------ Responsabilidad material (faltantes)

    /** Quiénes trabajaron en un turno de caja (lo abrió o vendió en él). */
    fun sessionWorkers(sessionId: String): List<App_user> = q.sessionWorkers(sessionId).executeAsList()

    fun charges(limit: Long = 300) = q.charges(limit).executeAsList()
    fun chargesOf(userId: String) = q.chargesOfUser(userId).executeAsList()
    fun chargesOfSession(sessionId: String) = q.chargesOfSession(sessionId).executeAsList()

    /**
     * Carga un faltante de caja a quienes trabajaron en el turno: [split] = usuario → céntimos (la suma
     * debe ser el faltante). Se les descontará del salario en la nómina.
     */
    fun applyCashShortage(sessionId: String, shortageCents: Long, split: Map<String, Long>, adminId: String): String? {
        if (shortageCents <= 0) return "No hay faltante"
        val parts = split.filterValues { it > 0 }
        if (parts.isEmpty()) return "Elige a quién se le aplica"
        if (parts.values.sum() != shortageCents) return "El reparto debe sumar ${shortageCents.moneyText()}"
        val session = db.cashQueries.sessionById(sessionId).executeAsOneOrNull() ?: return "La caja no existe"
        val area = OperationsService(db, deviceCode).locationName(session.location_id)
        val now = clock()
        db.transaction {
            parts.forEach { (userId, cents) ->
                val id = newId()
                q.insertCharge(id, userId, "CASH_SHORTAGE", sessionId, null, cents, cents, "Faltante de caja · $area · turno del ${shortDate(session.opened_at)}", adminId, now, now, deviceCode)
                audit(adminId, "MATERIAL_RESPONSIBILITY_APPLIED", "staff_charge", id, "${userName(userId)}: ${cents.moneyText()}")
            }
        }
        return null
    }

    /** Reparte [total] a partes iguales (el resto de céntimos, a los primeros). */
    fun splitEqually(total: Long, userIds: List<String>): Map<String, Long> {
        if (userIds.isEmpty()) return emptyMap()
        val each = total / userIds.size
        val rest = total - each * userIds.size
        return userIds.mapIndexed { i, id -> id to each + if (i < rest) 1 else 0 }.toMap()
    }

    /** Faltante de mercancía u otro cargo hecho a mano. */
    fun addCharge(userId: String, kind: String, amountCents: Long, description: String?, adminId: String): String? {
        if (amountCents <= 0) return "Indica el importe"
        if (kind !in setOf("CASH_SHORTAGE", "STOCK_SHORTAGE", "OTHER")) return "Tipo no válido"
        val now = clock()
        val id = newId()
        db.transaction {
            q.insertCharge(id, userId, kind, null, null, amountCents, amountCents, description?.trim()?.ifBlank { null }, adminId, now, now, deviceCode)
            audit(adminId, "MATERIAL_RESPONSIBILITY_APPLIED", "staff_charge", id, "${userName(userId)}: ${amountCents.moneyText()}")
        }
        return null
    }

    /** Perdona lo que queda por descontar de un faltante. */
    fun forgiveCharge(id: String, adminId: String): String? {
        val c = q.chargeById(id).executeAsOneOrNull() ?: return "El faltante no existe"
        if (c.status != "PENDING") return "Este faltante ya no está pendiente"
        val now = clock()
        db.transaction {
            q.setChargeRemaining(0, "FORGIVEN", c.payroll_id, now, id)
            audit(adminId, "MATERIAL_RESPONSIBILITY_FORGIVEN", "staff_charge", id, "${userName(c.user_id)}: ${c.remaining_cents.moneyText()}")
        }
        return null
    }

    // ------------------------------------------------------------------ Anticipos

    fun advances(limit: Long = 300) = q.advances(limit).executeAsList()

    /**
     * Anticipo de salario. En efectivo sale de la caja abierta de [locationId] (y se resta de su arqueo):
     * tiene que haber caja abierta y efectivo suficiente.
     */
    fun addAdvance(userId: String, amountCents: Long, method: String, locationId: String?, notes: String?, adminId: String): String? {
        if (amountCents <= 0) return "Indica el importe"
        if (method !in setOf("CASH", "TRANSFER", "OTHER")) return "Forma de pago no válida"
        val now = clock()
        val id = newId()
        return db.transactionWithResult {
            var sessionId: String? = null
            if (method == "CASH" && locationId != null) {
                val session = db.cashQueries.openAt(locationId).executeAsOneOrNull()
                    ?: return@transactionWithResult "La caja de esa área está cerrada. Ábrela o paga el anticipo por otra vía."
                val available = CashService(db, deviceCode, clock).summary(session.id)?.expectedCents ?: 0
                if (amountCents > available) return@transactionWithResult "En la caja hay ${available.coerceAtLeast(0).moneyText()}: no alcanza para el anticipo"
                sessionId = session.id
            }
            q.insertAdvance(id, userId, amountCents, amountCents, method, sessionId, notes?.trim()?.ifBlank { null }, adminId, now, now, deviceCode)
            audit(adminId, "STAFF_ADVANCE_GIVEN", "staff_advance", id, "${userName(userId)}: ${amountCents.moneyText()}")
            null
        }
    }

    /** Anula un anticipo que aún no se ha descontado (si salió de la caja, vuelve a contar en el arqueo). */
    fun cancelAdvance(id: String, adminId: String): String? {
        val a = q.advanceById(id).executeAsOneOrNull() ?: return "El anticipo no existe"
        if (a.status != "PENDING" || a.remaining_cents != a.amount_cents) return "Ya se descontó (todo o en parte) en una nómina"
        val now = clock()
        db.transaction {
            q.setAdvanceRemaining(0, "CANCELLED", null, now, id)
            audit(adminId, "STAFF_ADVANCE_CANCELLED", "staff_advance", id, "${userName(a.user_id)}: ${a.amount_cents.moneyText()}")
        }
        return null
    }

    // ------------------------------------------------------------------ Nómina

    /** Período que contiene [at], según el tipo (semana de lunes a domingo, quincena 1–15 / 16–fin, mes). */
    fun periodAround(at: Long, kind: String = periodKind(), offset: Int = 0): Pair<Long, Long> {
        val dayStart = com.example.colmado.platform.localDayStart(at)
        return when (kind) {
            "WEEKLY" -> {
                // Lunes de esta semana (1970-01-01 fue jueves)
                val days = ((dayStart / DAY) % 7 + 7 + 3) % 7
                var from = com.example.colmado.platform.localDayStart(dayStart, -days.toInt())
                from = com.example.colmado.platform.localDayStart(from, 7 * offset)
                from to com.example.colmado.platform.localDayStart(from, 7)
            }
            "BIWEEKLY" -> {
                var monthStart = com.example.colmado.platform.localMonthStart(at)
                val sixteenth = com.example.colmado.platform.localDayStart(monthStart, 15)
                var firstHalf = at < sixteenth
                repeat(kotlin.math.abs(offset)) {
                    if (offset < 0) { if (firstHalf) { monthStart = com.example.colmado.platform.localMonthStart(monthStart, -1) }; firstHalf = !firstHalf }
                    else { if (!firstHalf) { monthStart = com.example.colmado.platform.localMonthStart(monthStart, 1) }; firstHalf = !firstHalf }
                }
                val mid = com.example.colmado.platform.localDayStart(monthStart, 15)
                if (firstHalf) monthStart to mid else mid to com.example.colmado.platform.localMonthStart(monthStart, 1)
            }
            else -> {
                val from = com.example.colmado.platform.localMonthStart(at, offset)
                from to com.example.colmado.platform.localMonthStart(from, 1)
            }
        }
    }

    /** Calcula lo de una persona en [from, to) con su ficha. [bonusCents]: bonificación de esa nómina. */
    fun calculate(userId: String, from: Long, to: Long, bonusCents: Long = 0): PayCalc? {
        val p = profileOf(userId) ?: return null
        val shifts = q.shiftsOfUser(from, to, userId).executeAsList()
        val hoursMilli = attendance(userId, from, to).sumOf { a -> ((a.check_out ?: a.check_in) - a.check_in).coerceAtLeast(0) } * Qty.ONE / HOUR
        val sales = if (p.commission_base == "OWN_SALES") q.ownSalesBetween(userId, from, to).executeAsOne()
        else shifts.sumOf { q.sessionSales(it.id).executeAsOne() }
        val days = ((to - from + DAY / 2) / DAY).coerceAtLeast(1)
        val fixed = if (days >= 28) p.monthly_cents else (p.monthly_cents * days + 15) / 30
        val shiftPay = p.per_shift_cents * shifts.size
        val hourPay = p.per_hour_cents * hoursMilli / Qty.ONE
        val commission = (sales * p.commission_bp + 5_000) / 10_000
        val gross = fixed + shiftPay + hourPay + commission + bonusCents
        val legal = deductions().map { it.name to (gross * it.bp + 5_000) / 10_000 }
        // Anticipos y faltantes pendientes hasta el fin del período; lo que no cabe en el neto queda para la próxima
        var available = (gross - legal.sumOf { it.second }).coerceAtLeast(0)
        val advances = minOf(q.pendingAdvancesOf(userId, to).executeAsList().sumOf { it.remaining_cents }, available)
        available -= advances
        val charges = minOf(q.pendingChargesOf(userId, to).executeAsList().sumOf { it.remaining_cents }, available)
        return PayCalc(userId, shifts.size, hoursMilli, sales, fixed, shiftPay, hourPay, commission, bonusCents, legal, advances, charges)
    }

    fun payrolls(limit: Long = 60) = q.payrolls(limit).executeAsList()
    fun payroll(id: String) = q.payrollById(id).executeAsOneOrNull()
    fun lines(payrollId: String) = q.linesOfPayroll(payrollId).executeAsList()

    /** «NOM-01-0001». */
    fun number(p: Payroll): String {
        val device = db.syncQueries.selectDevice(p.origin_device).executeAsOneOrNull()?.number
        return "NOM" + (device?.let { "-" + it.toString().padStart(2, '0') } ?: "") + "-" + p.number.toString().padStart(4, '0')
    }

    /** Nómina en borrador del período, con una línea por cada persona con ficha activa. */
    fun createDraft(from: Long, to: Long, adminId: String, notes: String? = null): Result<String> = runCatching {
        require(to > from) { "El período no es válido" }
        val staff = members().filter { it.profile?.active == 1L }
        require(staff.isNotEmpty()) { "No hay personal con ficha activa. Crea las fichas en la pestaña Personal." }
        val now = clock()
        val id = newId()
        db.transaction {
            val number = q.maxPayrollNumber(deviceCode).executeAsOne() + 1
            q.insertPayroll(id, number, from, to, 0, 0, 0, notes?.trim()?.ifBlank { null }, adminId, now, now, deviceCode)
            staff.forEach { m ->
                val c = calculate(m.user.id, from, to) ?: return@forEach
                q.insertPayrollLine(
                    newId(), id, m.user.id, c.shifts.toLong(), c.hoursMilli, c.salesCents, c.fixedCents, c.shiftPayCents, c.hourPayCents, c.commissionCents,
                    c.bonusCents, c.grossCents, c.legalCents, legalText(c.legal), c.advancesCents, c.chargesCents, c.netCents, null, now, now, deviceCode,
                )
            }
            refreshTotals(id)
            audit(adminId, "PAYROLL_CREATED", "payroll", id, "${shortDate(from)} – ${shortDate(to - 1)}")
        }
        id
    }

    /** Cambia la bonificación de una línea (solo en borrador) y recalcula. */
    fun setBonus(lineId: String, bonusCents: Long, notes: String?): String? {
        if (bonusCents < 0) return "La bonificación no puede ser negativa"
        return recalcLine(lineId, bonusCents, notes)
    }

    private fun recalcLine(lineId: String, bonusCents: Long?, notes: String?): String? {
        val line = q.payrollLineById(lineId).executeAsOneOrNull() ?: return "La línea no existe"
        val payroll = payroll(line.payroll_id) ?: return "La nómina no existe"
        if (payroll.status != "DRAFT") return "La nómina ya está aprobada"
        val c = calculate(line.user_id, payroll.period_from, payroll.period_to, bonusCents ?: line.bonus_cents) ?: return "La persona ya no tiene ficha"
        val now = clock()
        db.transaction {
            q.updatePayrollLine(c.bonusCents, c.grossCents, c.legalCents, legalText(c.legal), c.advancesCents, c.chargesCents, c.netCents, notes ?: line.notes, now, line.id)
            refreshTotals(payroll.id)
        }
        return null
    }

    /** Vuelve a calcular todas las líneas de un borrador (p. ej. tras nuevos turnos, anticipos o faltantes). */
    fun recalculate(payrollId: String): String? {
        val p = payroll(payrollId) ?: return "La nómina no existe"
        if (p.status != "DRAFT") return "La nómina ya está aprobada"
        lines(payrollId).forEach { recalcLine(it.id, null, null)?.let { e -> return e } }
        return null
    }

    /**
     * Aprueba la nómina: se recalcula por última vez y se descuentan los anticipos y faltantes
     * (lo que cabía en el neto de cada uno). Después ya no cambia.
     */
    fun approve(payrollId: String, adminId: String): String? {
        recalculate(payrollId)?.let { return it }
        val p = payroll(payrollId) ?: return "La nómina no existe"
        val now = clock()
        db.transaction {
            lines(payrollId).forEach { line ->
                var adv = line.advances_cents
                q.pendingAdvancesOf(line.user_id, p.period_to).executeAsList().forEach { a ->
                    if (adv <= 0) return@forEach
                    val take = minOf(adv, a.remaining_cents)
                    adv -= take
                    val left = a.remaining_cents - take
                    q.setAdvanceRemaining(left, if (left == 0L) "DEDUCTED" else "PENDING", payrollId, now, a.id)
                }
                var ch = line.charges_cents
                q.pendingChargesOf(line.user_id, p.period_to).executeAsList().forEach { c ->
                    if (ch <= 0) return@forEach
                    val take = minOf(ch, c.remaining_cents)
                    ch -= take
                    val left = c.remaining_cents - take
                    q.setChargeRemaining(left, if (left == 0L) "DEDUCTED" else "PENDING", payrollId, now, c.id)
                }
            }
            q.setPayrollStatus("APPROVED", adminId, now, null, now, payrollId)
            audit(adminId, "PAYROLL_APPROVED", "payroll", payrollId, "${number(p)} · neto ${p.net_cents.moneyText()}")
        }
        return null
    }

    fun markPaid(payrollId: String, adminId: String): String? {
        val p = payroll(payrollId) ?: return "La nómina no existe"
        if (p.status != "APPROVED") return "Primero aprueba la nómina"
        val now = clock()
        db.transaction {
            q.setPayrollStatus("PAID", null, null, now, now, payrollId)
            audit(adminId, "PAYROLL_PAID", "payroll", payrollId, number(p))
        }
        return null
    }

    /** Solo se cancela un borrador (lo aprobado ya descontó anticipos y faltantes). */
    fun cancel(payrollId: String, adminId: String): String? {
        val p = payroll(payrollId) ?: return "La nómina no existe"
        if (p.status != "DRAFT") return "Solo se puede cancelar una nómina en borrador"
        val now = clock()
        db.transaction {
            q.setPayrollStatus("CANCELLED", null, null, null, now, payrollId)
            audit(adminId, "PAYROLL_CANCELLED", "payroll", payrollId, number(p))
        }
        return null
    }

    private fun refreshTotals(payrollId: String) {
        val ls = lines(payrollId)
        q.setPayrollTotals(
            ls.sumOf { it.gross_cents }, ls.sumOf { it.legal_cents + it.advances_cents + it.charges_cents }, ls.sumOf { it.net_cents }, clock(), payrollId,
        )
    }

    /** «Seguridad social=2500» por línea → lista. */
    fun legalOf(line: Payroll_line): List<Pair<String, Long>> = line.legal_detail.orEmpty().lines().mapNotNull { l ->
        val i = l.lastIndexOf('=')
        if (i <= 0) null else l.substring(i + 1).toLongOrNull()?.let { l.substring(0, i) to it }
    }

    private fun legalText(legal: List<Pair<String, Long>>) = legal.joinToString("\n") { "${it.first}=${it.second}" }.ifEmpty { null }

    fun userName(id: String) = db.usersQueries.selectById(id).executeAsOneOrNull()?.let { u -> profileOf(u.id)?.full_name?.takeIf { it.isNotBlank() } ?: u.name } ?: "—"

    private fun audit(userId: String, action: String, entity: String, id: String?, details: String?) =
        db.auditQueries.insert(newId(), clock(), userId, action, entity, id, details, deviceCode)

    companion object {
        const val KEY_DEDUCTIONS = "payroll_deductions"
        const val KEY_PERIOD = "payroll_period"
        val PERIODS = listOf("WEEKLY", "BIWEEKLY", "MONTHLY")
        const val HOUR = 3_600_000L
        const val DAY = 86_400_000L

        fun shortDate(millis: Long): String = com.example.colmado.platform.formatDateTime(millis).substringBefore(' ')
    }
}
