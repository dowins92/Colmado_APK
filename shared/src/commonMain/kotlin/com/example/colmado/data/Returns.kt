package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Document

/** Motivos de devolución (nomenclador). */
object ReturnReasons {
    val all = listOf(
        "Producto en mal estado", "Producto vencido", "El cliente se equivocó",
        "Error del vendedor", "No le gustó al cliente", "Otro",
    )

    /** Motivo de merma con el que se da de baja lo devuelto dañado. */
    const val DAMAGED_SHRINKAGE = "Devolución de cliente en mal estado"
}

/** Lo que aún se puede devolver de un producto de la venta (en milésimas de la unidad). */
data class ReturnableLine(
    val productId: String,
    val name: String,
    val unit: String,
    val decimals: Boolean,
    val unitPriceCents: Long,
    val soldMilli: Long,
    val returnedMilli: Long,
) {
    val availableMilli: Long get() = (soldMilli - returnedMilli).coerceAtLeast(0)
}

/** Un producto que devuelve el cliente; [damaged]: no vuelve a la venta (se da de baja como merma). */
data class ReturnItem(val productId: String, val qtyMilli: Long, val damaged: Boolean = false)

data class ReturnRecord(val doc: Document, val number: String, val saleNumber: String?, val user: String, val area: String, val refundCents: Long)

/**
 * Devoluciones de ventas: el cliente devuelve productos de una venta y se le reembolsa en efectivo
 * (descontando la parte proporcional del descuento que tuvo la venta). Lo que está bien vuelve a
 * las existencias del área; lo dañado entra y sale como merma, para que quede registrado.
 */
class ReturnsService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)
    private val warehouse = WarehouseSettings(db, deviceCode, clock)
    private val inventory = InventoryService(db, deviceCode, clock, allowNegativeStock = warehouse::allowNegativeStock)
    private val users = UserService(db, deviceCode, clock)

    /** ¿Puede este usuario registrar devoluciones? (administrador o vendedor con el permiso). */
    fun canRegister(userId: String): Boolean {
        val user = db.usersQueries.selectById(userId).executeAsOneOrNull() ?: return false
        return SellerPermission.RETURNS in users.permissionsOf(user)
    }

    /** Productos de la venta con lo vendido y lo ya devuelto. */
    fun returnable(saleId: String): List<ReturnableLine> {
        val returned = returnsOf(saleId).flatMap { db.documentsQueries.linesOf(it.id).executeAsList() }
            .groupBy { it.product_id }.mapValues { (_, l) -> l.sumOf { it.qty_milli } }
        return db.documentsQueries.linesWithProduct(saleId).executeAsList()
            .groupBy { it.product_id }
            .map { (productId, lines) ->
                val first = lines.first()
                val unit = db.catalogQueries.selectProductById(productId).executeAsOneOrNull()?.unit_id
                    ?.let { u -> warehouse.units().firstOrNull { it.id == u } }
                ReturnableLine(
                    productId = productId, name = first.product_name, unit = first.unit_abbr,
                    decimals = unit?.allows_decimals == 1L, unitPriceCents = first.unit_price_cents,
                    soldMilli = lines.sumOf { it.qty_milli }, returnedMilli = returned[productId] ?: 0,
                )
            }
    }

    fun returnsOf(saleId: String): List<Document> = db.documentsQueries.returnsOfSale(saleId).executeAsList()

    /** Importe a devolver: precio de lo devuelto menos la parte proporcional del descuento de la venta. */
    fun refundFor(sale: Document, items: List<ReturnItem>, lines: List<ReturnableLine> = returnable(sale.id)): Long {
        val gross = grossOf(items, lines)
        return gross - discountShare(sale, gross)
    }

    private fun grossOf(items: List<ReturnItem>, lines: List<ReturnableLine>): Long = items.sumOf { item ->
        val line = lines.first { it.productId == item.productId }
        line.unitPriceCents * item.qtyMilli / Qty.ONE
    }

    private fun discountShare(sale: Document, gross: Long): Long =
        if (sale.subtotal_cents <= 0 || sale.discount_cents <= 0) 0 else (gross * sale.discount_cents + sale.subtotal_cents / 2) / sale.subtotal_cents

    /** Registra la devolución (y la baja de lo dañado) en una sola transacción. */
    fun register(saleId: String, items: List<ReturnItem>, reason: String, notes: String?, userId: String): OperationResult {
        val sale = db.documentsQueries.selectDocument(saleId).executeAsOneOrNull() ?: return OperationResult.Failed("La venta no existe")
        if (sale.type != DocumentType.SALE.name) return OperationResult.Failed("Solo se devuelven productos de una venta")
        if (sale.status != "CONFIRMED") return OperationResult.Failed("Esa venta está anulada")
        if (!canRegister(userId)) return OperationResult.Failed("No tienes permiso para registrar devoluciones. Pídeselo al administrador.")
        val wanted = items.filter { it.qtyMilli > 0 }
        if (wanted.isEmpty()) return OperationResult.Failed("Indica qué productos devuelve el cliente")
        if (reason.isBlank()) return OperationResult.Failed("Elige el motivo de la devolución")
        val lines = returnable(saleId)
        wanted.forEach { item ->
            val line = lines.firstOrNull { it.productId == item.productId } ?: return OperationResult.Failed("Ese producto no está en la venta")
            if (item.qtyMilli > line.availableMilli) {
                return OperationResult.Failed("De «${line.name}» solo se pueden devolver ${Quantities.format(line.availableMilli)} ${line.unit}")
            }
        }
        val area = sale.location_from_id ?: return OperationResult.Failed("La venta no tiene área")
        val gross = grossOf(wanted, lines)
        val share = discountShare(sale, gross)
        val refund = gross - share
        // Si la venta se fió, la devolución rebaja la deuda (hasta lo fiado); el resto se paga en efectivo de la caja
        val credited = db.documentsQueries.paymentsOf(saleId).executeAsList().filter { it.method == PaymentMethod.CREDIT.name }.sumOf { it.amount_cents } -
            returnsOf(saleId).filter { it.status == "CONFIRMED" }.flatMap { db.documentsQueries.paymentsOf(it.id).executeAsList() }
                .filter { it.method == PaymentMethod.CREDIT.name }.sumOf { it.amount_cents }
        val toCredit = minOf(refund, maxOf(0, credited))
        val toCash = refund - toCredit
        val session = db.cashQueries.openAt(area).executeAsOneOrNull()

        return db.transactionWithResult {
            val posted = inventory.post(
                DocumentInput(
                    type = DocumentType.SALE_RETURN, userId = userId,
                    lines = wanted.map { item ->
                        val line = lines.first { it.productId == item.productId }
                        val cost = db.catalogQueries.selectProductById(item.productId).executeAsOne().cost_cents
                        LineInput(item.productId, item.qtyMilli, unitPriceCents = line.unitPriceCents, unitCostCents = cost)
                    },
                    toLocationId = area, relatedDocumentId = saleId, discountCents = share,
                    payments = listOfNotNull(
                        toCredit.takeIf { it > 0 }?.let { PaymentInput(PaymentMethod.CREDIT, it) },
                        toCash.takeIf { it > 0 }?.let { PaymentInput(PaymentMethod.CASH, it) },
                    ),
                    partyId = sale.party_id, cashSessionId = session?.id,
                    reason = reason.trim(), notes = notes?.trim()?.ifBlank { null },
                )
            )
            if (posted !is PostResult.Posted) rollback(OperationResult.Failed((posted as? PostResult.Invalid)?.reason ?: "No se pudo registrar"))
            val number = operations.number(operations.document(posted.documentId)!!)
            // Lo dañado no vuelve a la venta: se da de baja como merma, con su motivo
            val damaged = wanted.filter { it.damaged }
            if (damaged.isNotEmpty()) {
                val reasonId = warehouse.reasons().firstOrNull { it.name == ReturnReasons.DAMAGED_SHRINKAGE }?.id
                    ?: run {
                        warehouse.addReason(ReturnReasons.DAMAGED_SHRINKAGE, ReasonDirection.OUT, userId)
                        warehouse.reasons().first { it.name == ReturnReasons.DAMAGED_SHRINKAGE }.id
                    }
                val shrink = inventory.post(
                    DocumentInput(
                        type = DocumentType.SHRINKAGE, userId = userId,
                        lines = damaged.map { LineInput(it.productId, it.qtyMilli, unitCostCents = db.catalogQueries.selectProductById(it.productId).executeAsOne().cost_cents) },
                        fromLocationId = area, relatedDocumentId = posted.documentId, reasonId = reasonId,
                        notes = "Producto devuelto en mal estado ($number)",
                    )
                )
                if (shrink !is PostResult.Posted) rollback(OperationResult.Failed("No se pudo dar de baja lo dañado"))
            }
            OperationResult.Done(posted.documentId, number, pending = false)
        }
    }

    /** Devoluciones de un período (de un área o de todas). */
    fun returns(fromMillis: Long, toMillis: Long, locationId: String? = null): List<ReturnRecord> =
        db.documentsQueries.returnsBetween(fromMillis, toMillis, locationId).executeAsList().map { d ->
            val sale = d.related_document_id?.let { operations.document(it) }
            ReturnRecord(
                doc = d, number = operations.number(d), saleNumber = sale?.let { operations.number(it) },
                user = operations.userName(d.user_id), area = operations.locationName(d.location_to_id),
                refundCents = d.total_cents,
            )
        }

    /** Una devolución concreta (para su detalle). */
    fun record(returnId: String): ReturnRecord? {
        val doc = operations.document(returnId) ?: return null
        return returns(doc.created_at, doc.created_at + 1).firstOrNull { it.doc.id == returnId }
    }

    fun lines(returnId: String) = operations.lines(returnId)
}
