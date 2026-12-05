package com.example.colmado.data

import com.example.colmado.db.Cash_session
import com.example.colmado.db.ColmadoDatabase

/** Lo que vendió cada persona en un turno (la caja es del área: pueden vender el vendedor y la administradora). */
data class CashSeller(val userId: String, val name: String, val sales: Int, val totalCents: Long)

/** Moneda extranjera que hay en la caja: cobrada en ventas y comprada en el Mostrador. */
data class CashForeign(val code: String, val fromSalesCents: Long, val boughtCents: Long) {
    val totalCents: Long get() = fromSalesCents + boughtCents
}

/**
 * Arqueo de un turno. Todo en moneda base salvo [foreign]. El efectivo esperado es el fondo
 * inicial + ventas cobradas en efectivo (moneda base) + abonos de fiado en efectivo
 * − devoluciones pagadas en efectivo − lo pagado por compra de divisas.
 */
data class CashSummary(
    val session: Cash_session,
    val location: String,
    val openedBy: String,
    val closedBy: String?,
    val salesCount: Int,
    val salesCents: Long,
    val cashSalesCents: Long,
    val transferCents: Long,
    val cardCents: Long,
    val creditCents: Long,
    val foreignSalesBaseCents: Long,
    val surchargeCents: Long,
    val refundsCents: Long,
    val creditRefundsCents: Long,
    val returnsCount: Int,
    val currencyPaidCents: Long,
    val cashAbonosCents: Long,
    val otherAbonosCents: Long,
    val foreign: List<CashForeign>,
    val sellers: List<CashSeller>,
) {
    val open: Boolean get() = session.closed_at == null
    val expectedCents: Long get() = session.opening_cents + cashSalesCents + cashAbonosCents - refundsCents - currencyPaidCents
    /** Diferencia del arqueo (contado − esperado); null si aún no se ha cerrado. */
    val differenceCents: Long? get() = session.counted_cents?.let { it - (session.expected_cents ?: expectedCents) }
    /** El cierre se hizo con unos números y luego llegaron más movimientos de otro móvil. */
    val changedAfterClose: Boolean get() = session.expected_cents != null && session.expected_cents != expectedCents
}

/**
 * Cajas (turnos) por área de venta: hay que abrirla con su fondo para vender y se cierra con
 * el arqueo. La caja es del área, no de una persona: con ella abierta puede vender cualquiera
 * que tenga acceso al área, también la administradora desde su móvil (la caja le llega por la
 * sincronización y sus ventas vuelven a la caja del mismo modo).
 */
class CashService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)

    fun openAt(locationId: String): Cash_session? = db.cashQueries.openAt(locationId).executeAsOneOrNull()
    fun byId(id: String): Cash_session? = db.cashQueries.sessionById(id).executeAsOneOrNull()
    fun sessions(limit: Long = 60): List<Cash_session> = db.cashQueries.sessions(limit).executeAsList()
    fun openSessions(): List<Cash_session> = db.cashQueries.openSessions().executeAsList()

    fun open(locationId: String, openingCents: Long, userId: String): Result<String> {
        if (openingCents < 0) return Result.failure(IllegalArgumentException("El fondo no puede ser negativo"))
        openAt(locationId)?.let { return Result.failure(IllegalStateException("La caja de ${operations.locationName(locationId)} ya está abierta")) }
        val now = clock()
        val id = newId()
        db.transaction {
            db.cashQueries.open(id, locationId, userId, now, openingCents, now, now, deviceCode)
            db.auditQueries.insert(newId(), now, userId, "CASH_OPENED", "cash_session", id, operations.locationName(locationId), deviceCode)
        }
        return Result.success(id)
    }

    fun summary(sessionId: String): CashSummary? {
        val s = byId(sessionId) ?: return null
        val payments = db.cashQueries.sessionPayments(sessionId).executeAsList()
        val sales = payments.filter { it.doc_type == DocumentType.SALE.name }
        val returns = payments.filter { it.doc_type == DocumentType.SALE_RETURN.name }
        fun List<com.example.colmado.db.SessionPayments>.of(method: PaymentMethod, baseOnly: Boolean = false) =
            filter { it.method == method.name && (!baseOnly || it.currency_code == null) }.sumOf { it.amount }
        val purchases = db.cashQueries.sessionCurrencyPurchases(sessionId).executeAsList()
        val abonos = db.customersQueries.sessionCustomerPayments(sessionId).executeAsList()
        val foreignCodes = (sales.filter { it.method == PaymentMethod.CASH.name }.mapNotNull { it.currency_code } + purchases.map { it.currency_code }).toSortedSet()
        val sellers = db.cashQueries.sessionSellers(sessionId).executeAsList().map {
            CashSeller(it.user_id, operations.userName(it.user_id), it.sales.toInt(), it.total)
        }.sortedByDescending { it.totalCents }
        return CashSummary(
            session = s,
            location = operations.locationName(s.location_id),
            openedBy = operations.userName(s.user_id),
            closedBy = s.closed_by?.let { operations.userName(it) },
            salesCount = sellers.sumOf { it.sales },
            salesCents = sellers.sumOf { it.totalCents },
            cashSalesCents = sales.of(PaymentMethod.CASH, baseOnly = true),
            transferCents = sales.of(PaymentMethod.TRANSFER),
            cardCents = sales.of(PaymentMethod.CARD),
            creditCents = sales.of(PaymentMethod.CREDIT),
            foreignSalesBaseCents = sales.filter { it.method == PaymentMethod.CASH.name && it.currency_code != null }.sumOf { it.amount },
            surchargeCents = sales.sumOf { it.surcharge },
            refundsCents = returns.of(PaymentMethod.CASH),
            creditRefundsCents = returns.of(PaymentMethod.CREDIT),
            returnsCount = returns.sumOf { it.documents }.toInt(),
            currencyPaidCents = purchases.sumOf { it.base },
            cashAbonosCents = abonos.filter { it.method == PaymentMethod.CASH.name }.sumOf { it.amount },
            otherAbonosCents = abonos.filter { it.method != PaymentMethod.CASH.name }.sumOf { it.amount },
            foreign = foreignCodes.map { code ->
                CashForeign(
                    code,
                    fromSalesCents = sales.filter { it.method == PaymentMethod.CASH.name && it.currency_code == code }.sumOf { it.amount_currency },
                    boughtCents = purchases.filter { it.currency_code == code }.sumOf { it.amount_currency },
                )
            },
            sellers = sellers,
        )
    }

    /** Cierra la caja con lo contado (moneda base). Guarda lo esperado en ese momento. */
    fun close(sessionId: String, countedCents: Long, notes: String?, userId: String): Result<CashSummary> {
        if (countedCents < 0) return Result.failure(IllegalArgumentException("Lo contado no puede ser negativo"))
        val summary = summary(sessionId) ?: return Result.failure(IllegalArgumentException("La caja no existe"))
        if (!summary.open) return Result.failure(IllegalStateException("Esta caja ya está cerrada"))
        val now = clock()
        db.transaction {
            db.cashQueries.closeBy(now, summary.expectedCents, countedCents, notes?.trim()?.ifBlank { null }, userId, sessionId)
            val diff = countedCents - summary.expectedCents
            db.auditQueries.insert(newId(), now, userId, "CASH_CLOSED", "cash_session", sessionId, "diferencia $diff", deviceCode)
        }
        return Result.success(summary(sessionId)!!)
    }
}
