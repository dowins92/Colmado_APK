package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Customer_payment
import com.example.colmado.db.Document
import com.example.colmado.db.Party

/** Un cliente con lo que debe. */
data class CustomerBalance(val party: Party, val creditCents: Long, val paidCents: Long) {
    val debtCents: Long get() = creditCents - paidCents
}

/** Un movimiento de la cuenta del cliente: compra (fiada o no), devolución o abono. */
data class CustomerEntry(
    val at: Long,
    val title: String,
    val detail: String,
    /** Lo que cambia la deuda: + fiado, − devolución de fiado o abono. 0 si no la cambia. */
    val debtDeltaCents: Long,
    val amountCents: Long,
    val cancelled: Boolean,
    val documentId: String? = null,
    val paymentId: String? = null,
)

/**
 * Clientes y fiado. Lo fiado es la parte de una venta cobrada como CREDIT; el cliente la va
 * pagando con abonos, que entran en la caja abierta del área si se cobran allí.
 */
class CustomerService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)

    fun all(): List<Party> = db.documentsQueries.selectParties("CUSTOMER").executeAsList()
    fun byId(id: String): Party? = db.documentsQueries.selectParty(id).executeAsOneOrNull()

    fun balance(id: String): CustomerBalance? = byId(id)?.let { balanceOf(it) }

    private fun balanceOf(p: Party) = CustomerBalance(
        p, db.customersQueries.creditOf(p.id).executeAsOne(), db.customersQueries.paidOf(p.id).executeAsOne(),
    )

    /** Todos los clientes con su saldo; primero los que deben más. */
    fun balances(): List<CustomerBalance> =
        all().map { balanceOf(it) }.sortedWith(compareByDescending<CustomerBalance> { it.debtCents }.thenBy { it.party.name.lowercase() })

    fun totalDebtCents(): Long = balances().sumOf { maxOf(0, it.debtCents) }

    fun add(name: String, phone: String?, notes: String?, userId: String): Result<String> {
        val n = name.trim()
        if (n.isEmpty()) return Result.failure(IllegalArgumentException("Indica el nombre del cliente"))
        if (all().any { it.name.equals(n, true) }) return Result.failure(IllegalArgumentException("Ya hay un cliente con ese nombre"))
        val now = clock()
        val id = newId()
        db.documentsQueries.insertParty(id, "CUSTOMER", n, phone?.trim()?.ifBlank { null }, null, null, notes?.trim()?.ifBlank { null }, now, now, deviceCode)
        audit(userId, "CUSTOMER_ADDED", "party", id, n)
        return Result.success(id)
    }

    fun update(id: String, name: String, phone: String?, notes: String?, userId: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "Indica el nombre del cliente"
        if (all().any { it.id != id && it.name.equals(n, true) }) return "Ya hay un cliente con ese nombre"
        db.documentsQueries.updateParty(n, phone?.trim()?.ifBlank { null }, notes?.trim()?.ifBlank { null }, clock(), id)
        audit(userId, "CUSTOMER_UPDATED", "party", id, n)
        return null
    }

    /** Se quita de la lista (no se puede si aún debe). */
    fun remove(id: String, userId: String): String? {
        val b = balance(id) ?: return "El cliente no existe"
        if (b.debtCents > 0) return "${b.party.name} todavía debe dinero"
        db.documentsQueries.softDeleteParty(clock(), id)
        audit(userId, "CUSTOMER_REMOVED", "party", id, null)
        return null
    }

    /**
     * Registra un abono. Si se cobra en un área con la caja abierta, entra en esa caja
     * (el efectivo cuenta en el arqueo).
     */
    fun pay(
        partyId: String, amountCents: Long, method: PaymentMethod, locationId: String?, notes: String?, userId: String,
        /** Transferencia: código que da la aplicación del banco y teléfono de quien transfirió (obligatorios). */
        transferCode: String? = null, payerPhone: String? = null,
    ): Result<String> {
        val b = balance(partyId) ?: return Result.failure(IllegalArgumentException("El cliente no existe"))
        if (method !in listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER, PaymentMethod.CARD)) {
            return Result.failure(IllegalArgumentException("Forma de pago no válida para un abono"))
        }
        if (amountCents <= 0) return Result.failure(IllegalArgumentException("Indica cuánto paga"))
        if (b.debtCents <= 0) return Result.failure(IllegalStateException("${b.party.name} no debe nada"))
        if (amountCents > b.debtCents) return Result.failure(IllegalArgumentException("${b.party.name} solo debe ${b.debtCents.moneyText()}"))
        val transfer = method == PaymentMethod.TRANSFER
        if (transfer) TransferProof.check(db, transferCode, payerPhone)?.let { return Result.failure(IllegalArgumentException(it)) }
        val session = locationId?.let { db.cashQueries.openAt(it).executeAsOneOrNull() }
        val now = clock()
        val id = newId()
        db.transaction {
            db.customersQueries.insertCustomerPayment(
                id, partyId, locationId, session?.id, userId, method.name, amountCents, notes?.trim()?.ifBlank { null }, now, now, deviceCode,
                if (transfer) TransferProof.code(transferCode) else null, if (transfer) TransferProof.phone(payerPhone) else null,
            )
            audit(userId, "CUSTOMER_PAID", "customer_payment", id, "${b.party.name}: $amountCents")
        }
        return Result.success(id)
    }

    /** Anula un abono hecho por error (solo el administrador). */
    fun cancelPayment(paymentId: String, userId: String): String? {
        val user = db.usersQueries.selectById(userId).executeAsOneOrNull() ?: return "Usuario no válido"
        if (user.role != "ADMIN") return "Solo el administrador puede anular un abono"
        val p = db.customersQueries.customerPaymentById(paymentId).executeAsOneOrNull() ?: return "El abono no existe"
        if (p.status != "CONFIRMED") return "Ese abono ya está anulado"
        db.customersQueries.cancelCustomerPayment(clock(), paymentId)
        audit(userId, "CUSTOMER_PAYMENT_CANCELLED", "customer_payment", paymentId, null)
        return null
    }

    fun payments(partyId: String): List<Customer_payment> = db.customersQueries.customerPaymentsOf(partyId).executeAsList()
    fun documents(partyId: String, limit: Long = 100): List<Document> = db.customersQueries.documentsOfCustomer(partyId, limit).executeAsList()

    /** Cuenta del cliente: compras, devoluciones y abonos, del más reciente al más antiguo. */
    fun history(partyId: String): List<CustomerEntry> {
        val docs = documents(partyId).map { d ->
            val credit = db.documentsQueries.paymentsOf(d.id).executeAsList().filter { it.method == PaymentMethod.CREDIT.name }.sumOf { it.amount_cents }
            val isSale = d.type == DocumentType.SALE.name
            val delta = if (d.status != "CONFIRMED") 0 else if (isSale) credit else -credit
            CustomerEntry(
                at = d.created_at,
                title = (if (isSale) "Compra " else "Devolución ") + operations.number(d),
                detail = when {
                    credit == 0L -> if (isSale) "Pagada al momento" else "Reembolso en efectivo"
                    isSale && credit == d.total_cents -> "Fiada"
                    isSale -> "Fiado ${credit.moneyText()} de ${d.total_cents.moneyText()}"
                    else -> "Rebaja lo que debe"
                },
                debtDeltaCents = delta, amountCents = d.total_cents, cancelled = d.status == "CANCELLED", documentId = d.id,
            )
        }
        val paid = payments(partyId).map { p ->
            CustomerEntry(
                at = p.created_at, title = "Abono", detail = PaymentLabels.of(p.method) + (p.notes?.let { " · $it" } ?: ""),
                debtDeltaCents = if (p.status == "CONFIRMED") -p.amount_cents else 0, amountCents = p.amount_cents,
                cancelled = p.status != "CONFIRMED", paymentId = p.id,
            )
        }
        return (docs + paid).sortedByDescending { it.at }
    }

    private fun audit(userId: String, action: String, entity: String, id: String, details: String?) =
        db.auditQueries.insert(newId(), clock(), userId, action, entity, id, details, deviceCode)
}

internal fun Long.moneyText(): String {
    val abs = if (this < 0) -this else this
    val units = (abs / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return (if (this < 0) "-" else "") + "$" + units + "." + (abs % 100).toString().padStart(2, '0')
}
