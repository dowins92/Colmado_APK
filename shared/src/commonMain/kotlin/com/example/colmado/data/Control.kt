package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Stock_count

/** Resumen de un conteo: cuántos productos se contaron y cuánto valen las diferencias (al costo). */
data class CountSummary(val total: Int, val counted: Int, val differences: Int, val shortageCents: Long, val surplusCents: Long)

/**
 * Conteo físico: al abrirlo se guarda lo que dice el sistema de cada producto de la ubicación; se
 * anota lo contado (se puede dejar a medias) y al cerrarlo las diferencias se ajustan con un
 * documento de conteo físico (CFI). Lo que no se contó no se toca.
 */
class StockCountService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val warehouse = WarehouseSettings(db, deviceCode, clock)
    private val inventory = InventoryService(db, deviceCode, clock, allowNegativeStock = { true })
    private val operations = OperationsService(db, deviceCode, clock)

    fun list(limit: Long = 50): List<Stock_count> = db.countsQueries.counts(limit).executeAsList()
    fun byId(id: String): Stock_count? = db.countsQueries.countById(id).executeAsOneOrNull()
    fun lines(countId: String) = db.countsQueries.countLines(countId).executeAsList()

    /** Abre un conteo (o devuelve el que ya está abierto en esa ubicación). */
    fun open(locationId: String, notes: String?, userId: String): String {
        db.countsQueries.openCountAt(locationId).executeAsOneOrNull()?.let { return it.id }
        return db.transactionWithResult {
            val now = clock()
            val id = newId()
            db.countsQueries.insertCount(id, locationId, notes?.trim()?.ifBlank { null }, userId, now, now, deviceCode)
            db.stockQueries.productsWithStock(locationId).executeAsList().forEach { p ->
                db.countsQueries.insertCountLine(newId(), id, p.id, p.qty_milli, now, now, deviceCode)
            }
            db.auditQueries.insert(newId(), now, userId, "COUNT_OPENED", "stock_count", id, operations.locationName(locationId), deviceCode)
            id
        }
    }

    fun setCounted(lineId: String, countedMilli: Long?) {
        require(countedMilli == null || countedMilli >= 0) { "La cantidad contada no puede ser negativa" }
        db.countsQueries.setCounted(countedMilli, clock(), lineId)
    }

    fun summary(countId: String): CountSummary {
        val lines = lines(countId)
        var shortage = 0L; var surplus = 0L; var diffs = 0
        lines.forEach { l ->
            val counted = l.counted_milli ?: return@forEach
            val delta = counted - l.system_milli
            if (delta != 0L) diffs++
            if (delta < 0) shortage += -delta * l.cost_cents / Qty.ONE else surplus += delta * l.cost_cents / Qty.ONE
        }
        return CountSummary(lines.size, lines.count { it.counted_milli != null }, diffs, shortage, surplus)
    }

    /**
     * Cierra el conteo: ajusta cada producto contado a lo contado (respecto a la existencia de
     * ahora, por si hubo movimientos mientras se contaba). Devuelve el número del ajuste, o null si no hubo diferencias.
     */
    fun close(countId: String, userId: String): Result<String?> {
        val count = byId(countId) ?: return Result.failure(IllegalArgumentException("El conteo no existe"))
        if (count.status != "OPEN") return Result.failure(IllegalStateException("Este conteo ya está cerrado"))
        val adjustments = lines(countId).mapNotNull { l ->
            val counted = l.counted_milli ?: return@mapNotNull null
            val delta = counted - inventory.stockOf(l.product_id, count.location_id)
            if (delta == 0L) null else LineInput(l.product_id, delta, unitCostCents = l.cost_cents)
        }
        return db.transactionWithResult {
            val now = clock()
            var number: String? = null
            var documentId: String? = null
            if (adjustments.isNotEmpty()) {
                val r = inventory.post(
                    DocumentInput(DocumentType.PHYSICAL_COUNT, userId, adjustments, toLocationId = count.location_id, notes = "Conteo físico"),
                )
                if (r !is PostResult.Posted) rollback(Result.failure(IllegalStateException((r as? PostResult.Invalid)?.reason ?: "No se pudo ajustar")))
                documentId = r.documentId
                number = operations.number(operations.document(r.documentId)!!)
            }
            db.countsQueries.closeCount(documentId, now, countId)
            db.auditQueries.insert(newId(), now, userId, "COUNT_CLOSED", "stock_count", countId, number ?: "sin diferencias", deviceCode)
            Result.success(number)
        }
    }

    fun cancel(countId: String, userId: String) {
        val now = clock()
        db.countsQueries.cancelCount(now, countId)
        db.auditQueries.insert(newId(), now, userId, "COUNT_CANCELLED", "stock_count", countId, null, deviceCode)
    }
}

/** Un movimiento del kardex, con el documento que lo produjo. */
data class KardexEntry(val at: Long, val document: String, val type: DocumentType, val deltaMilli: Long, val balanceMilli: Long, val user: String, val cancelled: Boolean)

/** Historial de movimientos (kardex) de un producto en una ubicación. */
class KardexService(private val db: ColmadoDatabase, private val deviceCode: String) {
    private val operations = OperationsService(db, deviceCode)
    private val warehouse = WarehouseSettings(db, deviceCode)

    fun entries(productId: String, locationId: String, limit: Long = 200): List<KardexEntry> {
        val users = HashMap<String, String>()
        return db.movementsQueries.kardex(productId, locationId, limit).executeAsList().map { m ->
            val type = DocumentType.valueOf(m.doc_type)
            val device = db.syncQueries.selectDevice(m.doc_device).executeAsOneOrNull()?.number
            KardexEntry(
                at = m.created_at, document = warehouse.format(type, m.doc_number, device), type = type,
                deltaMilli = m.qty_delta_milli, balanceMilli = m.balance_after_milli,
                user = users.getOrPut(m.user_id) { operations.userName(m.user_id) }, cancelled = m.doc_status == "CANCELLED",
            )
        }
    }
}

/** Fila de un reporte por producto. */
data class ProductFigure(val productId: String, val name: String, val unit: String, val qtyMilli: Long, val amountCents: Long)

/** Totales de un período. Importes al costo salvo [salesCents] (precio de venta). */
data class PeriodReport(
    val salesCents: Long,
    val costOfSalesCents: Long,
    val entriesCents: Long,
    val exitsCents: Long,
    val shrinkageCents: Long,
    val countLossCents: Long,
    val countGainCents: Long,
    val returnsCents: Long,
    val topSold: List<ProductFigure>,
    val leastSold: List<ProductFigure>,
    val losses: List<ProductFigure>,
) {
    val grossProfitCents: Long get() = salesCents - costOfSalesCents
    val totalLossCents: Long get() = shrinkageCents + countLossCents - countGainCents
}

/** Reportes de Almacén por período: ventas y ganancia bruta, entradas y salidas, pérdidas, más y menos vendidos. */
class ReportsService(private val db: ColmadoDatabase, private val deviceCode: String) {
    fun period(fromMillis: Long, toMillis: Long): PeriodReport {
        val lines = db.documentsQueries.confirmedLinesBetween(fromMillis, toMillis).executeAsList()
        val products = ProductService(db, deviceCode).all().associateBy { it.id }
        fun costOf(qty: Long, unitCost: Long) = kotlin.math.abs(qty) * unitCost / Qty.ONE
        fun ofType(vararg t: DocumentType) = lines.filter { l -> t.any { it.name == l.type } }

        val sales = ofType(DocumentType.SALE)
        val counts = ofType(DocumentType.PHYSICAL_COUNT, DocumentType.ADJUSTMENT)
        val shrink = ofType(DocumentType.SHRINKAGE)
        fun figures(source: List<com.example.colmado.db.ConfirmedLinesBetween>, amount: (com.example.colmado.db.ConfirmedLinesBetween) -> Long) =
            source.groupBy { it.product_id }.mapNotNull { (id, l) ->
                val p = products[id] ?: return@mapNotNull null
                ProductFigure(id, p.name, p.unit_abbr, l.sumOf { kotlin.math.abs(it.qty_milli) }, l.sumOf(amount))
            }

        val sold = figures(sales) { it.total_cents }.sortedByDescending { it.amountCents }
        // Menos vendidos: productos activos con existencias, de los que menos se vendió (incluye los que no se vendieron)
        val stocked = db.stockQueries.allStock().executeAsList().filter { it.qty_milli > 0 }.map { it.product_id }.toSet()
        val soldById = sold.associateBy { it.productId }
        val least = products.values.filter { it.active == 1L && it.id in stocked }
            .map { p -> soldById[p.id] ?: ProductFigure(p.id, p.name, p.unit_abbr, 0, 0) }
            .sortedWith(compareBy({ it.qtyMilli }, { it.name })).take(10)
        val losses = (figures(shrink) { costOf(it.qty_milli, it.unit_cost_cents) } +
            figures(counts.filter { it.qty_milli < 0 }) { costOf(it.qty_milli, it.unit_cost_cents) })
            .groupBy { it.productId }.map { (_, f) -> f.first().copy(qtyMilli = f.sumOf { it.qtyMilli }, amountCents = f.sumOf { it.amountCents }) }
            .sortedByDescending { it.amountCents }

        return PeriodReport(
            salesCents = sales.sumOf { it.total_cents },
            costOfSalesCents = sales.sumOf { costOf(it.qty_milli, it.unit_cost_cents) },
            entriesCents = ofType(DocumentType.PURCHASE, DocumentType.RECEIPT).sumOf { costOf(it.qty_milli, it.unit_cost_cents) },
            exitsCents = ofType(DocumentType.INTERNAL_USE, DocumentType.SHRINKAGE, DocumentType.SUPPLIER_RETURN).sumOf { costOf(it.qty_milli, it.unit_cost_cents) },
            shrinkageCents = shrink.sumOf { costOf(it.qty_milli, it.unit_cost_cents) },
            countLossCents = counts.filter { it.qty_milli < 0 }.sumOf { costOf(it.qty_milli, it.unit_cost_cents) },
            countGainCents = counts.filter { it.qty_milli > 0 }.sumOf { costOf(it.qty_milli, it.unit_cost_cents) },
            returnsCents = ofType(DocumentType.SALE_RETURN).sumOf { it.total_cents },
            topSold = sold.take(10),
            leastSold = least,
            losses = losses.take(10),
        )
    }
}

/** Producto por debajo de su mínimo (o agotado) en una ubicación. */
data class StockAlert(val productId: String, val name: String, val unit: String, val location: String, val qtyMilli: Long, val minMilli: Long) {
    val soldOut: Boolean get() = qtyMilli <= 0
}

/** Producto cuyo precio deja menos margen que el mínimo (el costo subió y el precio no). */
data class MarginAlert(val productId: String, val name: String, val unit: String, val costCents: Long, val priceCents: Long, val marginBp: Long, val suggestedCents: Long)

/** Historial del costo de un producto: una entrada o producción que lo cambió. */
data class CostHistoryEntry(
    val at: Long,
    val document: String?,
    val cancelled: Boolean,
    val supplier: String?,
    val qtyMilli: Long,
    val purchaseCostCents: Long,
    val costBeforeCents: Long,
    val costAfterCents: Long,
    val method: CostingMethod,
    /** Entrada en divisas: moneda, tasa usada y costo de la compra en esa moneda. */
    val currencyCode: String?,
    val rateMicro: Long?,
    val foreignCostCents: Long?,
)

/** Alertas de Almacén: mínimos, agotados, margen bajo y lo pendiente de recibir. */
class AlertsService(private val db: ColmadoDatabase, private val deviceCode: String) {
    private val operations = OperationsService(db, deviceCode)

    fun stock(): List<StockAlert> {
        val units = WarehouseSettings(db, deviceCode).units().associateBy { it.id }
        return operations.locations().flatMap { loc ->
            db.stockQueries.belowMinimum(loc.id).executeAsList().map { p ->
                StockAlert(p.id, p.name, units[p.unit_id]?.abbreviation ?: "", loc.name, p.qty_milli, p.min_stock_milli)
            }
        }.sortedWith(compareBy({ !it.soldOut }, { it.location }, { it.name }))
    }

    fun pendingTransfers() = operations.pendingTransfers()
    fun pendingOrders() = PurchaseOrderService(db, deviceCode).pending()

    /** Productos activos con costo cuyo precio queda por debajo del margen mínimo (si está configurado). */
    fun lowMargins(): List<MarginAlert> {
        val settings = WarehouseSettings(db, deviceCode)
        val min = settings.minMarginBp()
        if (min <= 0) return emptyList()
        return ProductService(db, deviceCode).all()
            .filter { it.active == 1L && it.cost_cents > 0 }
            .mapNotNull { p ->
                val margin = (p.price_cents - p.cost_cents) * 10_000 / p.cost_cents
                if (margin >= min) null
                else MarginAlert(p.id, p.name, p.unit_abbr, p.cost_cents, p.price_cents, margin, settings.suggestedPrice(p.cost_cents))
            }
            .sortedBy { it.marginBp }
    }

    /** Pone el precio sugerido (o el que se indique) a un producto con margen bajo. */
    fun applyPrice(productId: String, priceCents: Long, userId: String): String? {
        if (priceCents <= 0) return "El precio debe ser mayor que cero"
        val p = db.catalogQueries.selectProductById(productId).executeAsOneOrNull() ?: return "El producto no existe"
        val now = nowMillis()
        db.transaction {
            db.catalogQueries.updatePrice(priceCents, p.cost_cents, now, productId)
            db.auditQueries.insert(newId(), now, userId, "PRICE_FROM_MARGIN", "product", productId, "${p.price_cents} → $priceCents", deviceCode)
        }
        DataChanges.notifyChanged()
        return null
    }

    /** Cómo fue cambiando el costo de un producto (lo más reciente primero). */
    fun costHistory(productId: String, limit: Long = 50): List<CostHistoryEntry> =
        db.costsQueries.costHistory(productId, limit).executeAsList().map { c ->
            CostHistoryEntry(
                c.created_at,
                c.document_id?.let { operations.document(it) }?.let { operations.number(it) },
                c.doc_status == "CANCELLED", c.supplier_name, c.qty_milli, c.purchase_cost_cents, c.cost_before_cents, c.cost_after_cents,
                CostingMethod.entries.firstOrNull { it.name == c.method } ?: CostingMethod.AVERAGE,
                c.currency_code, c.rate_micro, c.foreign_cost_cents,
            )
        }

    fun count(todayIso: String? = null): Int = stock().size + lowMargins().size + pendingTransfers().size + pendingOrders().size +
        (todayIso?.let { expiringLots(it, 30).size } ?: 0)

    internal fun expiringLots(todayIso: String, withinDays: Long): List<ExpiryAlert> {
        val today = IsoDates.epochDay(todayIso) ?: return emptyList()
        val products = ProductService(db, deviceCode).all().associateBy { it.id }
        return db.documentsQueries.entryLinesForExpiry().executeAsList().groupBy { it.product_id }.flatMap { (productId, entries) ->
            val p = products[productId] ?: return@flatMap emptyList<ExpiryAlert>()
            var left = db.stockQueries.totalOf(productId).executeAsOne()
            val alerts = ArrayList<ExpiryAlert>()
            for (e in entries) {
                if (left <= 0) break
                val fromThisLot = minOf(left, e.qty_milli)
                left -= fromThisLot
                val expires = e.expires_on ?: continue
                val days = (IsoDates.epochDay(expires) ?: continue) - today
                if (days <= withinDays) alerts += ExpiryAlert(productId, p.name, p.unit_abbr, expires, fromThisLot, days)
            }
            alerts
        }.sortedBy { it.daysLeft }
    }
}

/** Lote que vence pronto (o ya venció) y del que probablemente aún queda en existencia. */
data class ExpiryAlert(
    val productId: String,
    val name: String,
    val unit: String,
    val expiresOn: String,
    /** Lo que se estima que queda de ese lote. */
    val qtyMilli: Long,
    val daysLeft: Long,
) {
    val expired: Boolean get() = daysLeft < 0
}

/** Fechas "aaaa-mm-dd" ↔ número de día (para contar los días que faltan). */
object IsoDates {
    fun epochDay(iso: String): Long? {
        val p = iso.trim().split('-').mapNotNull { it.toIntOrNull() }
        if (p.size != 3) return null
        var (y, m, d) = Triple(p[0], p[1], p[2])
        if (m !in 1..12 || d !in 1..31) return null
        // Algoritmo de días civiles (Howard Hinnant)
        y -= if (m <= 2) 1 else 0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468
    }

    /** "31/12/2026" o "31-12-26" → "2026-12-31"; null si no es una fecha válida. */
    fun fromDayMonthYear(text: String): String? {
        val p = text.trim().split('/', '-', '.').mapNotNull { it.trim().toIntOrNull() }
        if (p.size != 3) return null
        val (d, m, y0) = Triple(p[0], p[1], p[2])
        val y = if (y0 < 100) 2000 + y0 else y0
        if (m !in 1..12 || d !in 1..31 || y !in 2000..2100) return null
        val iso = "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
        return iso.takeIf { epochDay(it) != null }
    }

    fun toDayMonthYear(iso: String): String = iso.split('-').let { if (it.size == 3) "${it[2]}/${it[1]}/${it[0]}" else iso }
}

/**
 * Vencimientos: para cada producto con lotes fechados se supone que sale primero lo más antiguo,
 * así que la existencia actual corresponde a las entradas más recientes. Avisa de los lotes que
 * vencen en [withinDays] días (o ya vencieron) y de los que aún queda algo.
 */
fun AlertsService.expiring(todayIso: String, withinDays: Long = 30): List<ExpiryAlert> = expiringLots(todayIso, withinDays)
