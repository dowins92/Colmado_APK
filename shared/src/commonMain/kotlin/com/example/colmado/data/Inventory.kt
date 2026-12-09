package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/**
 * Tipos de documento y cómo mueven el inventario.
 * - OUT: sale de la ubicación origen.  - IN: entra en la ubicación destino.
 * - MOVE: sale del origen y entra en el destino (transferencias).
 * - SIGNED: la cantidad de cada línea lleva signo (ajustes y conteo físico) y se aplica al destino.
 */
enum class DocumentType(val direction: Direction, val label: String) {
    SALE(Direction.OUT, "Venta"),
    SALE_RETURN(Direction.IN, "Devolución de venta"),
    PURCHASE(Direction.IN, "Compra a proveedor"),
    RECEIPT(Direction.IN, "Recepción de mercancía"),
    ISSUE(Direction.MOVE, "Salida a venta o elaboración"),
    INTERNAL_USE(Direction.OUT, "Consumo interno"),
    SHRINKAGE(Direction.OUT, "Merma / dañado"),
    SUPPLIER_RETURN(Direction.OUT, "Devolución a proveedor"),
    TRANSFER(Direction.MOVE, "Transferencia"),
    ADJUSTMENT(Direction.SIGNED, "Ajuste"),
    PHYSICAL_COUNT(Direction.SIGNED, "Conteo físico"),
    /** Producción en un área de elaboración: consume materias primas (−) y da el producto elaborado (+). */
    PRODUCTION(Direction.SIGNED, "Producción"),
    UNBUNDLE(Direction.SIGNED, "Desagregación");

    enum class Direction { IN, OUT, MOVE, SIGNED }
}

enum class PaymentMethod { CASH, TRANSFER, CARD, OTHER, CREDIT }

data class LineInput(
    val productId: String,
    val qtyMilli: Long,
    val unitPriceCents: Long = 0,
    val unitCostCents: Long = 0,
    val discountCents: Long = 0,
    /** Vencimiento del lote (aaaa-mm-dd), en entradas. */
    val expiresOn: String? = null,
)

/**
 * Un pago. [amountCents] y [surchargeCents] van en moneda base; si se paga en otra moneda,
 * [currencyCode], [rateMicro] y [amountCurrencyCents] registran la conversión aplicada.
 */
data class PaymentInput(
    val method: PaymentMethod,
    val amountCents: Long,
    val receivedCents: Long? = null,
    val changeCents: Long? = null,
    val reference: String? = null,
    val currencyCode: String? = null,
    val rateMicro: Long? = null,
    val amountCurrencyCents: Long? = null,
    val surchargeCents: Long = 0,
    /** Transferencia: teléfono de quien transfirió (el código del banco va en [reference]). */
    val payerPhone: String? = null,
)

data class DocumentInput(
    val type: DocumentType,
    val userId: String,
    val lines: List<LineInput>,
    val fromLocationId: String? = null,
    val toLocationId: String? = null,
    val partyId: String? = null,
    val cashSessionId: String? = null,
    val relatedDocumentId: String? = null,
    val discountCents: Long = 0,
    val payments: List<PaymentInput> = emptyList(),
    val reason: String? = null,
    /** Motivo del nomenclador (obligatorio en ajustes y conteos). */
    val reasonId: String? = null,
    val notes: String? = null,
)

sealed interface PostResult {
    data class Posted(val documentId: String, val number: Long) : PostResult
    data class InsufficientStock(val productId: String, val locationId: String, val availableMilli: Long, val requestedMilli: Long) : PostResult
    data class Invalid(val reason: String) : PostResult
}

private class StockShortage(val result: PostResult.InsufficientStock) : Exception()

/**
 * Registra documentos de inventario. Todo ocurre en UNA transacción: cabecera, líneas, pagos,
 * movimientos y existencias se guardan juntos o no se guarda nada.
 */
class InventoryService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
    /** Si es false (por defecto), no se puede dejar una existencia en negativo. */
    private val allowNegativeStock: () -> Boolean = { false },
) {
    /**
     * Registra y confirma el documento. Con [pending] (transferencias que exigen confirmación) queda
     * como borrador «pendiente de recibir»: guarda las líneas pero no mueve existencias hasta [confirmPending].
     */
    fun post(input: DocumentInput, pending: Boolean = false): PostResult {
        validate(input)?.let { return PostResult.Invalid(it) }
        return try {
            db.transactionWithResult {
                val now = clock()
                val docId = newId()
                val number = nextNumber(input.type)
                val subtotal = input.lines.sumOf { lineTotal(it) }
                // El recargo (p. ej. por transferencia) lo paga el cliente: forma parte del total
                val surcharge = input.payments.sumOf { it.surchargeCents }
                db.documentsQueries.insertDocument(
                    id = docId, type = input.type.name, number = number,
                    location_from_id = input.fromLocationId, location_to_id = input.toLocationId,
                    party_id = input.partyId, user_id = input.userId, cash_session_id = input.cashSessionId,
                    related_document_id = input.relatedDocumentId, reason = input.reason, notes = input.notes,
                    subtotal_cents = subtotal, discount_cents = input.discountCents,
                    total_cents = subtotal - input.discountCents + surcharge,
                    created_at = now, updated_at = now, origin_device = deviceCode, surcharge_cents = surcharge, reason_id = input.reasonId,
                )
                input.lines.forEachIndexed { index, line ->
                    val lineId = newId()
                    db.documentsQueries.insertLine(
                        lineId, docId, (index + 1).toLong(), line.productId, line.qtyMilli, line.unitPriceCents,
                        line.unitCostCents, line.discountCents, lineTotal(line), now, deviceCode, line.expiresOn,
                    )
                    if (!pending) applyLine(input, docId, lineId, line, now)
                }
                input.payments.forEach { p ->
                    val transfer = p.method == PaymentMethod.TRANSFER
                    db.documentsQueries.insertPayment(
                        newId(), docId, p.method.name, p.amountCents, p.receivedCents, p.changeCents,
                        if (transfer) TransferProof.code(p.reference) ?: p.reference else p.reference, now, deviceCode,
                        p.currencyCode, p.rateMicro, p.amountCurrencyCents, p.surchargeCents,
                        if (transfer) TransferProof.phone(p.payerPhone) ?: p.payerPhone else p.payerPhone,
                    )
                }
                if (!pending) db.documentsQueries.markConfirmed(now, docId)
                PostResult.Posted(docId, number)
            }
        } catch (e: StockShortage) {
            e.result // la transacción ya se revirtió
        }
    }

    /**
     * Anula un documento confirmado: genera los movimientos inversos (el historial no se toca)
     * y lo marca como anulado, en una sola transacción.
     */
    fun cancel(documentId: String, userId: String, reason: String): PostResult {
        val doc = db.documentsQueries.selectDocument(documentId).executeAsOneOrNull() ?: return PostResult.Invalid("El documento no existe")
        if (doc.status == "DRAFT") {
            if (reason.isBlank()) return PostResult.Invalid("Indica el motivo")
            val now = clock()
            db.transaction {
                db.documentsQueries.markDraftCancelled(now, userId, reason, documentId)
                db.auditQueries.insert(newId(), now, userId, "DOCUMENT_CANCELLED", "document", documentId, reason, deviceCode)
            }
            return PostResult.Posted(documentId, doc.number)
        }
        if (doc.status != "CONFIRMED") return PostResult.Invalid("Solo se pueden anular documentos confirmados")
        if (reason.isBlank()) return PostResult.Invalid("Indica el motivo de la anulación")
        return try {
            db.transactionWithResult {
                val now = clock()
                db.movementsQueries.ofDocument(documentId).executeAsList().forEach { m ->
                    move(documentId, m.document_line_id, m.product_id, m.location_id, -m.qty_delta_milli, userId, now)
                }
                db.documentsQueries.markCancelled(now, userId, reason, documentId)
                db.auditQueries.insert(newId(), now, userId, "DOCUMENT_CANCELLED", "document", documentId, reason, deviceCode)
                PostResult.Posted(documentId, doc.number)
            }
        } catch (e: StockShortage) {
            e.result
        }
    }

    /**
     * Confirma la recepción de un documento pendiente (transferencia): mueve ahora las existencias,
     * con el usuario que recibe, y lo marca como confirmado.
     */
    fun confirmPending(documentId: String, userId: String): PostResult {
        val doc = db.documentsQueries.selectDocument(documentId).executeAsOneOrNull() ?: return PostResult.Invalid("El documento no existe")
        if (doc.status != "DRAFT") return PostResult.Invalid("Este documento ya no está pendiente")
        val type = DocumentType.valueOf(doc.type)
        val input = DocumentInput(type, userId, emptyList(), fromLocationId = doc.location_from_id, toLocationId = doc.location_to_id)
        return try {
            db.transactionWithResult {
                val now = clock()
                db.documentsQueries.linesOf(documentId).executeAsList().forEach { l ->
                    applyLine(input, documentId, l.id, LineInput(l.product_id, l.qty_milli), now)
                }
                db.documentsQueries.markConfirmed(now, documentId)
                db.auditQueries.insert(newId(), now, userId, "DOCUMENT_RECEIVED", "document", documentId, null, deviceCode)
                PostResult.Posted(documentId, doc.number)
            }
        } catch (e: StockShortage) {
            e.result
        }
    }

    fun stockOf(productId: String, locationId: String): Long =
        db.stockQueries.quantityOf(productId, locationId).executeAsOneOrNull() ?: 0L

    private fun validate(input: DocumentInput): String? {
        if (input.lines.isEmpty()) return "El documento no tiene líneas"
        if (input.lines.any { it.qtyMilli == 0L }) return "Hay líneas con cantidad cero"
        if (input.type.direction != DocumentType.Direction.SIGNED && input.lines.any { it.qtyMilli < 0 }) return "Las cantidades deben ser positivas"
        if (input.type == DocumentType.ADJUSTMENT && input.reasonId == null) return "Elige el motivo del ajuste"
        // Venta cobrada por transferencia: el código del banco y el teléfono son obligatorios
        if (input.type == DocumentType.SALE) input.payments.filter { it.method == PaymentMethod.TRANSFER }.forEach { p ->
            TransferProof.check(db, p.reference, p.payerPhone)?.let { return it }
        }
        return when (input.type.direction) {
            DocumentType.Direction.OUT -> if (input.fromLocationId == null) "Falta la ubicación de origen" else null
            DocumentType.Direction.IN, DocumentType.Direction.SIGNED -> if (input.toLocationId == null) "Falta la ubicación de destino" else null
            DocumentType.Direction.MOVE -> when {
                input.fromLocationId == null || input.toLocationId == null -> "Faltan las ubicaciones de origen y destino"
                input.fromLocationId == input.toLocationId -> "El origen y el destino deben ser distintos"
                else -> null
            }
        }
    }

    private fun applyLine(input: DocumentInput, docId: String, lineId: String, line: LineInput, now: Long) {
        when (input.type.direction) {
            DocumentType.Direction.OUT -> move(docId, lineId, line.productId, input.fromLocationId!!, -line.qtyMilli, input.userId, now)
            DocumentType.Direction.IN -> move(docId, lineId, line.productId, input.toLocationId!!, line.qtyMilli, input.userId, now)
            DocumentType.Direction.SIGNED -> move(docId, lineId, line.productId, input.toLocationId!!, line.qtyMilli, input.userId, now)
            DocumentType.Direction.MOVE -> {
                move(docId, lineId, line.productId, input.fromLocationId!!, -line.qtyMilli, input.userId, now)
                move(docId, lineId, line.productId, input.toLocationId!!, line.qtyMilli, input.userId, now)
            }
        }
    }

    /** Un movimiento: actualiza la existencia y deja constancia inmutable del cambio. */
    private fun move(docId: String, lineId: String, productId: String, locationId: String, delta: Long, userId: String, now: Long) {
        db.stockQueries.ensureRow(productId, locationId, now)
        val current = db.stockQueries.quantityOf(productId, locationId).executeAsOne()
        val after = current + delta
        if (after < 0 && !allowNegativeStock()) {
            throw StockShortage(PostResult.InsufficientStock(productId, locationId, current, -delta))
        }
        db.stockQueries.addQuantity(delta, now, productId, locationId)
        db.movementsQueries.insert(newId(), docId, lineId, productId, locationId, delta, after, userId, now, deviceCode)
    }

    private fun nextNumber(type: DocumentType): Long {
        db.documentsQueries.ensureSequence(type.name)
        db.documentsQueries.incrementSequence(type.name)
        return db.documentsQueries.currentSequence(type.name).executeAsOne()
    }

    private fun lineTotal(line: LineInput): Long =
        line.unitPriceCents * line.qtyMilli / Qty.ONE - line.discountCents
}
