package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Currency

/** Divisa que se puede comprar ahora: activa, no es la base y tiene tasa. */
data class BuyableCurrency(val currency: Currency, val rateMicro: Long)

/**
 * Compra de divisas en el Mostrador (USD, EUR…). Siempre en efectivo: se paga al cliente
 * en moneda base con la tasa vigente de la moneda frente a la base. Ese efectivo sale de la
 * caja (se resta de la recaudación) y la divisa comprada entra en ella.
 */
class CurrencyPurchaseService(
    private val db: ColmadoDatabase,
    private val currencies: CurrencyService,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    fun buyable(): List<BuyableCurrency> = currencies.active()
        .filter { it.is_base == 0L }
        .mapNotNull { c -> currencies.currentRate(c.code)?.let { BuyableCurrency(c, it) } }

    /**
     * Efectivo en moneda base que hay ahora en la caja abierta de [locationId] (lo que debe haber según
     * el arqueo), o null si la caja está cerrada. Con él se paga la divisa: no se puede pagar más.
     */
    fun cashAvailable(locationId: String): Long? =
        db.cashQueries.openAt(locationId).executeAsOneOrNull()?.let { CashService(db, deviceCode, clock).summary(it.id)?.expectedCents }

    /** Efectivo en moneda base a pagar por [amountCents] de la divisa (redondeo al céntimo más cercano). */
    fun payout(amountCents: Long, rateMicro: Long): Long = Rates.toBase(amountCents, rateMicro)

    sealed interface Result {
        data class Done(val id: String, val baseCents: Long) : Result
        data class Error(val message: String) : Result
    }

    /**
     * Registra la compra. [shownRateMicro] es la tasa que vio el vendedor: si el administrador
     * la cambió entretanto, no se registra y hay que confirmar de nuevo.
     */
    fun buy(code: String, amountCents: Long, shownRateMicro: Long, userId: String, locationId: String): Result {
        if (amountCents <= 0) return Result.Error("Indica la cantidad que entrega el cliente")
        val buyable = buyable().firstOrNull { it.currency.code == code }
            ?: return Result.Error("No se puede comprar $code: no está activa o no tiene tasa")
        if (buyable.rateMicro != shownRateMicro) {
            return Result.Error("La tasa de $code cambió a ${Rates.format(buyable.rateMicro)}. Revisa el importe y confirma de nuevo.")
        }
        val base = payout(amountCents, buyable.rateMicro)
        if (base <= 0) return Result.Error("La cantidad es demasiado pequeña")
        val now = clock()
        val id = newId()
        val baseCode = currencies.base()?.code ?: ""
        val failure = db.transactionWithResult {
            // Se paga con el efectivo de la caja del área: tiene que estar abierta y tener bastante
            val cashSession = db.cashQueries.openAt(locationId).executeAsOneOrNull()?.id
                ?: return@transactionWithResult "La caja de esta área está cerrada. Ábrela para comprar divisas."
            val available = CashService(db, deviceCode, clock).summary(cashSession)?.expectedCents ?: 0
            if (base > available) {
                return@transactionWithResult "En la caja hay ${available.coerceAtLeast(0).plain()} $baseCode en efectivo: no alcanza para pagar ${base.plain()} $baseCode. Compra una cantidad menor."
            }
            db.currencyPurchasesQueries.insert(id, locationId, cashSession, userId, code, amountCents, buyable.rateMicro, base, now, now, deviceCode)
            db.auditQueries.insert(
                newId(), now, userId, "CURRENCY_BOUGHT", "currency_purchase", id,
                "${amountCents.plain()} $code × ${Rates.format(buyable.rateMicro)} = ${base.plain()} ${currencies.base()?.code ?: ""}".trim(),
                deviceCode,
            )
            null
        }
        failure?.let { return Result.Error(it) }
        return Result.Done(id, base)
    }

    /** Totales por divisa comprados en [locationId] entre [fromMillis] (incl.) y [toMillis] (excl.). */
    fun totalsAt(locationId: String, fromMillis: Long, toMillis: Long) =
        db.currencyPurchasesQueries.totalsAt(locationId, fromMillis, toMillis).executeAsList()

    fun recentAt(locationId: String, limit: Long = 20) = db.currencyPurchasesQueries.recentAt(locationId, limit).executeAsList()

    /** Efectivo en moneda base pagado en compras de divisas durante el turno de caja. */
    fun cashPaidOutOf(cashSessionId: String): Long = db.currencyPurchasesQueries.cashPaidOutOf(cashSessionId).executeAsOne()

    private fun Long.plain(): String = "${this / 100}" + (this % 100).let { if (it == 0L) "" else "," + it.toString().padStart(2, '0') }
}
