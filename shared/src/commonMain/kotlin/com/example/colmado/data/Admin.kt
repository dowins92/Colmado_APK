package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Currency

/** Monedas y tasas de cambio. Los precios están en la moneda base; el resto se convierte. */
class CurrencyService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    fun all(): List<Currency> = db.currenciesQueries.selectAll().executeAsList()
    fun active(): List<Currency> = db.currenciesQueries.selectActive().executeAsList()
    fun base(): Currency? = db.currenciesQueries.selectBase().executeAsOneOrNull()

    /** Unidades de moneda base por 1 unidad de [code], en millonésimas; la base vale 1. */
    fun currentRate(code: String): Long? =
        if (base()?.code == code) ONE_MICRO
        else db.currenciesQueries.currentRate(code).executeAsOneOrNull()?.rate_micro

    fun history(code: String, limit: Long = 10) = db.currenciesQueries.rateHistory(code, limit).executeAsList()

    fun add(code: String, name: String, symbol: String, userId: String): String? {
        val c = code.trim().uppercase()
        if (!Regex("[A-Z]{3}").matches(c)) return "El código debe tener 3 letras (p. ej. USD)"
        if (name.isBlank() || symbol.isBlank()) return "Indica el nombre y el símbolo"
        if (all().any { it.code == c }) return "La moneda $c ya existe"
        val now = clock()
        db.currenciesQueries.insertCurrency(c, name.trim(), symbol.trim(), 0, now, now, deviceCode)
        audit(userId, "CURRENCY_ADDED", c)
        return null
    }

    fun update(code: String, name: String, symbol: String, userId: String): String? {
        if (name.isBlank() || symbol.isBlank()) return "Indica el nombre y el símbolo"
        db.currenciesQueries.update(name.trim(), symbol.trim(), clock(), code)
        audit(userId, "CURRENCY_UPDATED", code)
        return null
    }

    fun setActive(code: String, active: Boolean, userId: String) {
        db.currenciesQueries.setActive(if (active) 1 else 0, clock(), code)
        audit(userId, if (active) "CURRENCY_ENABLED" else "CURRENCY_DISABLED", code)
    }

    /** Registra una tasa nueva (el historial se conserva). */
    fun setRate(code: String, rateMicro: Long, userId: String): String? {
        if (base()?.code == code) return "La moneda base siempre vale 1"
        if (rateMicro <= 0) return "La tasa debe ser mayor que cero"
        db.currenciesQueries.insertRate(newId(), code, rateMicro, userId, clock(), deviceCode)
        audit(userId, "EXCHANGE_RATE_SET", "$code = ${Rates.format(rateMicro)}")
        return null
    }

    /** Importe en [code] → moneda base (redondeo al céntimo más cercano). */
    fun toBase(amountCents: Long, code: String): Long? = currentRate(code)?.let { Rates.toBase(amountCents, it) }

    /** Importe en moneda base → [code] (redondeo hacia arriba: el cliente nunca paga de menos). */
    fun fromBase(baseCents: Long, code: String): Long? = currentRate(code)?.let { Rates.fromBase(baseCents, it) }

    private fun audit(userId: String, action: String, details: String) =
        db.auditQueries.insert(newId(), clock(), userId, action, "currency", null, details, deviceCode)

    companion object {
        const val ONE_MICRO = 1_000_000L
    }
}

/** Aritmética de tasas en millonésimas, solo con enteros. */
object Rates {
    fun toBase(amountCents: Long, rateMicro: Long): Long = (amountCents * rateMicro + CurrencyService.ONE_MICRO / 2) / CurrencyService.ONE_MICRO
    fun fromBase(baseCents: Long, rateMicro: Long): Long = (baseCents * CurrencyService.ONE_MICRO + rateMicro - 1) / rateMicro

    /** "320,5" o "320.50" → 320500000; null si no es válido. */
    fun parse(text: String): Long? {
        val clean = text.trim().replace(',', '.')
        if (!Regex("\\d{1,9}(\\.\\d{1,6})?").matches(clean)) return null
        val (int, frac) = clean.split('.').let { it[0] to it.getOrElse(1) { "" } }
        return int.toLong() * CurrencyService.ONE_MICRO + frac.padEnd(6, '0').toLong()
    }

    /** 320500000 → "320,5" */
    fun format(rateMicro: Long): String {
        val int = rateMicro / CurrencyService.ONE_MICRO
        val frac = (rateMicro % CurrencyService.ONE_MICRO).toString().padStart(6, '0').trimEnd('0')
        return if (frac.isEmpty()) "$int" else "$int,$frac"
    }
}

/** Ajustes del negocio guardados en la tabla setting. */
class BusinessSettings(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    /** Recargo por pago con transferencia, en centésimas de punto (10 % = 1000). Lo paga el cliente. */
    fun transferSurchargeBp(): Long = db.settingsQueries.get(KEY_TRANSFER_SURCHARGE).executeAsOneOrNull()?.toLongOrNull() ?: 0

    fun setTransferSurchargeBp(bp: Long, userId: String): String? {
        if (bp < 0 || bp > 10_000) return "El porcentaje debe estar entre 0 y 100"
        db.settingsQueries.put(KEY_TRANSFER_SURCHARGE, bp.toString(), clock())
        db.auditQueries.insert(newId(), clock(), userId, "TRANSFER_SURCHARGE_SET", "setting", KEY_TRANSFER_SURCHARGE, Percent.format(bp), deviceCode)
        return null
    }

    /** Recargo a cobrar sobre [amountCents] pagados por transferencia (redondeo al céntimo más cercano). */
    fun transferSurcharge(amountCents: Long): Long = (amountCents * transferSurchargeBp() + 5_000) / 10_000

    companion object {
        const val KEY_TRANSFER_SURCHARGE = "transfer_surcharge_bp"
    }
}

/** Porcentajes en centésimas de punto: "10" → 1000, "2,5" → 250. */
object Percent {
    fun parse(text: String): Long? {
        val clean = text.trim().replace(',', '.').removeSuffix("%").trim()
        if (!Regex("\\d{1,3}(\\.\\d{1,2})?").matches(clean)) return null
        val (int, frac) = clean.split('.').let { it[0] to it.getOrElse(1) { "" } }
        return int.toLong() * 100 + frac.padEnd(2, '0').toLong()
    }

    fun format(bp: Long): String {
        val frac = (bp % 100).toString().padStart(2, '0').trimEnd('0')
        return (bp / 100).toString() + (if (frac.isEmpty()) "" else ",$frac") + " %"
    }
}

/** Áreas de venta y almacenes. */
class LocationService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    fun all() = db.locationsQueries.selectActive().executeAsList()

    /** [kind]: "SALES_AREA", "WAREHOUSE" o "PRODUCTION" (área de elaboración); el almacén central ya existe y es único. */
    fun add(name: String, kind: String, userId: String): String? {
        if (name.isBlank()) return "El nombre es obligatorio"
        if (kind !in setOf("SALES_AREA", "WAREHOUSE", "PRODUCTION")) return "Tipo de ubicación no válido"
        if (all().any { it.name.equals(name.trim(), ignoreCase = true) }) return "Ya existe una ubicación con ese nombre"
        val now = clock()
        val id = newId()
        db.locationsQueries.insert(id, name.trim(), kind, now, now, deviceCode)
        db.auditQueries.insert(newId(), now, userId, "LOCATION_ADDED", "location", id, name.trim(), deviceCode)
        DataChanges.notifyChanged() // el selector de área y las pantallas abiertas se actualizan
        return null
    }

    fun rename(id: String, name: String, userId: String): String? {
        if (name.isBlank()) return "El nombre es obligatorio"
        val now = clock()
        db.locationsQueries.rename(name.trim(), now, id)
        db.auditQueries.insert(newId(), now, userId, "LOCATION_RENAMED", "location", id, name.trim(), deviceCode)
        DataChanges.notifyChanged()
        return null
    }

    /**
     * Elimina una ubicación (queda borrada, no se pierde su historial). Solo si está vacía y sin
     * nada pendiente: sin mercancía, sin caja abierta, sin transferencias por recibir ni pedidos.
     * El almacén central y la última área de venta no se pueden eliminar. Devuelve un error o null.
     */
    fun remove(id: String, userId: String): String? {
        val loc = db.locationsQueries.selectById(id).executeAsOneOrNull()?.takeIf { it.deleted_at == null } ?: return "Esa ubicación ya no existe"
        val q = db.locationsQueries
        when {
            loc.kind == "CENTRAL" -> return "El almacén central no se puede eliminar"
            loc.kind == "SALES_AREA" && all().count { it.kind == "SALES_AREA" } <= 1 -> return "Debe quedar al menos un área de venta"
            q.stockLeftAt(id).executeAsOne() > 0 -> return "Todavía hay mercancía en «${loc.name}». Pásala a otra ubicación con una transferencia o una salida, o ajústala, y vuelve a intentarlo."
            CashService(db, deviceCode).openAt(id) != null -> return "La caja de «${loc.name}» está abierta. Ciérrala antes de eliminar el área."
            q.pendingDocumentsAt(id).executeAsOne() > 0 -> return "Hay transferencias pendientes de recibir en «${loc.name}». Recíbelas o anúlalas primero."
            q.pendingRequestsAt(id).executeAsOne() > 0 -> return "Hay pedidos de materias primas pendientes de «${loc.name}». Atiéndelos o recházalos primero."
        }
        val now = clock()
        db.transaction {
            // Los usuarios dejan de tener asignada esa área (el cambio viaja con cada usuario al sincronizar)
            q.usersAt(id).executeAsList().forEach { u ->
                db.usersQueries.unassignLocation(u, id)
                db.usersQueries.touch(now, u)
            }
            q.softDelete(now, id)
            db.auditQueries.insert(newId(), now, userId, "LOCATION_REMOVED", "location", id, loc.name, deviceCode)
        }
        DataChanges.notifyChanged()
        return null
    }
}
