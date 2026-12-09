package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Document

/** Las tres operaciones de Almacén y los tipos de documento que agrupa cada una. */
enum class OperationKind(val title: String, val singular: String, val types: List<DocumentType>) {
    Entradas("Entradas", "Entrada", listOf(DocumentType.PURCHASE, DocumentType.RECEIPT)),
    Salidas("Salidas", "Salida", listOf(DocumentType.ISSUE, DocumentType.INTERNAL_USE, DocumentType.SHRINKAGE, DocumentType.SUPPLIER_RETURN)),
    Transferencias("Transferencias", "Transferencia", listOf(DocumentType.TRANSFER)),
}

/** Una línea de la operación: cantidad en milésimas de la unidad; costo unitario en céntimos. */
/** Línea de una operación. [expiresOn] (aaaa-mm-dd): vencimiento del lote, solo en entradas. */
/** [foreignCostCents]: en una entrada en divisas, el costo unitario en esa moneda ([unitCostCents] va en moneda base). */
data class OperationLine(val productId: String, val qtyMilli: Long, val unitCostCents: Long = 0, val expiresOn: String? = null, val foreignCostCents: Long? = null)

sealed interface OperationResult {
    /** [pending]: transferencia que queda pendiente de recibir. */
    data class Done(val documentId: String, val number: String, val pending: Boolean) : OperationResult
    data class Failed(val message: String) : OperationResult
}

/**
 * Entradas, salidas y transferencias de Almacén sobre [InventoryService]: valida, numera
 * (ENT-01-0001), actualiza el costo de los productos al recibir mercancía y gestiona las
 * transferencias pendientes de confirmar.
 */
class OperationsService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    val warehouse = WarehouseSettings(db, deviceCode, clock)
    private val inventory = InventoryService(db, deviceCode, clock, allowNegativeStock = warehouse::allowNegativeStock)

    fun locations() = db.locationsQueries.selectActive().executeAsList()
    fun locationName(id: String?): String = id?.let { db.locationsQueries.selectById(it).executeAsOneOrNull()?.name } ?: "—"
    fun userName(id: String): String = db.usersQueries.selectById(id).executeAsOneOrNull()?.name ?: "—"
    fun partyName(id: String?): String? = id?.let { db.documentsQueries.selectParty(it).executeAsOneOrNull()?.name }
    fun reasonName(id: String?): String? = id?.let { rid -> warehouse.reasons().firstOrNull { it.id == rid }?.name }

    fun suppliers() = db.documentsQueries.selectParties("SUPPLIER").executeAsList()

    fun addSupplier(name: String, phone: String?, userId: String): Result<String> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("Indica el nombre del proveedor"))
        if (suppliers().any { it.name.equals(name.trim(), true) }) return Result.failure(IllegalArgumentException("Ese proveedor ya existe"))
        val now = clock()
        val id = newId()
        db.documentsQueries.insertParty(id, "SUPPLIER", name.trim(), phone?.trim()?.ifBlank { null }, null, null, null, now, now, deviceCode)
        db.auditQueries.insert(newId(), now, userId, "SUPPLIER_ADDED", "party", id, name.trim(), deviceCode)
        return Result.success(id)
    }

    fun documents(kind: OperationKind, limit: Long = 60): List<Document> =
        // Las desagregaciones (DES-…) se ven junto a las salidas
        db.documentsQueries.documentsOfTypes((kind.types + if (kind == OperationKind.Salidas) listOf(DocumentType.UNBUNDLE) else emptyList()).map { it.name }, limit).executeAsList()

    fun pendingTransfers(): List<Document> = db.documentsQueries.pendingOfType(DocumentType.TRANSFER.name).executeAsList()

    fun document(id: String) = db.documentsQueries.selectDocument(id).executeAsOneOrNull()
    fun lines(documentId: String) = db.documentsQueries.linesWithProduct(documentId).executeAsList()

    fun stockOf(productId: String, locationId: String): Long = inventory.stockOf(productId, locationId)

    /** Número visible: prefijo, número corto del dispositivo que lo hizo (si ya se sincronizó) y consecutivo. */
    fun number(doc: Document): String {
        val device = db.syncQueries.selectDevice(doc.origin_device).executeAsOneOrNull()?.number
        return warehouse.format(DocumentType.valueOf(doc.type), doc.number, device)
    }

    /**
     * Registra la operación. En las entradas se actualiza el costo de cada producto (costo promedio
     * o último costo, según la configuración); las transferencias quedan pendientes si se exige
     * confirmar la recepción.
     */
    fun post(
        type: DocumentType,
        userId: String,
        lines: List<OperationLine>,
        fromLocationId: String? = null,
        toLocationId: String? = null,
        partyId: String? = null,
        reasonId: String? = null,
        notes: String? = null,
        /** Entrada pagada en otra moneda: su código y la tasa usada (micro-unidades de moneda base por unidad). */
        currencyCode: String? = null,
        rateMicro: Long? = null,
    ): OperationResult {
        if (lines.isEmpty()) return OperationResult.Failed("Añade al menos un producto")
        if (lines.any { it.qtyMilli <= 0 }) return OperationResult.Failed("Todas las cantidades deben ser mayores que cero")
        if (type == DocumentType.SHRINKAGE && reasonId == null) return OperationResult.Failed("Elige el motivo de la merma")
        val isEntry = type in OperationKind.Entradas.types
        val pending = type == DocumentType.TRANSFER && warehouse.transferRequiresConfirmation()

        // Costo nuevo de cada producto, calculado con las existencias de antes de la entrada
        val newCosts = if (isEntry) lines.filter { it.unitCostCents > 0 }.associate { l -> l.productId to newCost(l) } else emptyMap()
        val before = newCosts.keys.associateWith { id ->
            db.catalogQueries.selectProductById(id).executeAsOne().cost_cents to maxOf(0L, db.stockQueries.totalOf(id).executeAsOne() ?: 0L)
        }

        val input = DocumentInput(
            type = type, userId = userId,
            lines = lines.map { l ->
                val product = db.catalogQueries.selectProductById(l.productId).executeAsOne()
                LineInput(l.productId, l.qtyMilli, unitPriceCents = if (isEntry) l.unitCostCents else 0, unitCostCents = if (isEntry) l.unitCostCents else product.cost_cents, expiresOn = if (isEntry) l.expiresOn else null)
            },
            fromLocationId = fromLocationId, toLocationId = toLocationId,
            partyId = partyId, reasonId = reasonId, notes = notes?.trim()?.ifBlank { null },
        )
        return when (val r = db.transactionWithResult { inventory.post(input, pending).also { r -> if (r is PostResult.Posted) afterEntry(r.documentId, userId, lines, newCosts, before, currencyCode, rateMicro) } }) {
            is PostResult.Posted -> {
                val doc = document(r.documentId)!!
                OperationResult.Done(r.documentId, number(doc), pending)
            }
            is PostResult.InsufficientStock -> OperationResult.Failed(shortageMessage(r))
            is PostResult.Invalid -> OperationResult.Failed(r.reason)
        }
    }

    fun confirmReception(documentId: String, userId: String): OperationResult = when (val r = inventory.confirmPending(documentId, userId)) {
        is PostResult.Posted -> OperationResult.Done(documentId, number(document(documentId)!!), pending = false)
        is PostResult.InsufficientStock -> OperationResult.Failed(shortageMessage(r))
        is PostResult.Invalid -> OperationResult.Failed(r.reason)
    }

    /** Anula: genera los movimientos inversos (o descarta la transferencia pendiente). Nada se borra. */
    fun cancel(documentId: String, userId: String, reason: String): OperationResult = when (val r = inventory.cancel(documentId, userId, reason)) {
        is PostResult.Posted -> OperationResult.Done(documentId, number(document(documentId)!!), pending = false)
        is PostResult.InsufficientStock -> OperationResult.Failed(shortageMessage(r) + " No se puede anular: ya salió mercancía de esa entrada.")
        is PostResult.Invalid -> OperationResult.Failed(r.reason)
    }

    /**
     * Tras confirmar una entrada (en la misma transacción): moneda y tasa si fue en divisas, costo
     * nuevo de cada producto y su rastro en el historial del costo.
     */
    private fun afterEntry(
        documentId: String, userId: String, lines: List<OperationLine>, newCosts: Map<String, Long>,
        before: Map<String, Pair<Long, Long>>, currencyCode: String?, rateMicro: Long?,
    ) {
        val now = clock()
        if (currencyCode != null && rateMicro != null) {
            db.documentsQueries.setDocumentCurrency(currencyCode, rateMicro, documentId)
            lines.forEachIndexed { i, l -> l.foreignCostCents?.let { db.documentsQueries.setLineForeignCost(it, documentId, (i + 1).toLong()) } }
        }
        val method = warehouse.costingMethod().name
        newCosts.forEach { (id, cost) ->
            db.catalogQueries.updateCost(cost, now, id)
            val (costBefore, stockBefore) = before.getValue(id)
            val line = lines.first { it.productId == id }
            db.costsQueries.insertCostChange(newId(), id, documentId, lines.filter { it.productId == id }.sumOf { it.qtyMilli }, line.unitCostCents, costBefore, cost, stockBefore, method, userId, now, deviceCode)
        }
    }

    /** Costo nuevo del producto al entrar [line] (promedio o último costo, según la configuración). */
    internal fun newCost(line: OperationLine): Long {
        val product = db.catalogQueries.selectProductById(line.productId).executeAsOne()
        return when (warehouse.costingMethod()) {
            CostingMethod.LAST -> line.unitCostCents
            CostingMethod.AVERAGE -> {
                val before = maxOf(0L, db.stockQueries.totalOf(line.productId).executeAsOne() ?: 0L)
                val totalQty = before + line.qtyMilli
                if (before == 0L || product.cost_cents == 0L) line.unitCostCents
                else (before * product.cost_cents + line.qtyMilli * line.unitCostCents + totalQty / 2) / totalQty
            }
        }
    }

    private fun shortageMessage(r: PostResult.InsufficientStock): String {
        val name = db.catalogQueries.selectProductById(r.productId).executeAsOneOrNull()?.name ?: "un producto"
        return "No hay suficiente «$name» en ${locationName(r.locationId)}: hay ${Quantities.format(r.availableMilli)} y se piden ${Quantities.format(r.requestedMilli)}."
    }
}

/** Cantidades en milésimas: 2500 → "2,5"; 3000 → "3". */
object Quantities {
    fun format(milli: Long): String {
        val sign = if (milli < 0) "-" else ""
        val abs = kotlin.math.abs(milli)
        val frac = (abs % 1000).toString().padStart(3, '0').trimEnd('0')
        return sign + (abs / 1000).toString() + if (frac.isEmpty()) "" else ",$frac"
    }

    /** "2,5" → 2500; con [decimals] = false solo enteros. null si no es válido. */
    fun parse(text: String, decimals: Boolean = true): Long? {
        val clean = text.trim().replace(',', '.')
        val pattern = if (decimals) "\\d{1,7}(\\.\\d{1,3})?" else "\\d{1,7}"
        if (!Regex(pattern).matches(clean)) return null
        val (int, frac) = clean.split('.').let { it[0] to it.getOrElse(1) { "" } }
        return int.toLong() * 1000 + frac.padEnd(3, '0').toLong()
    }
}
