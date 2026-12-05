package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Document
import com.example.colmado.db.Party
import com.example.colmado.db.Purchase_order

/** Proveedores: datos de contacto, compras recibidas y productos que suministran. */
class SupplierService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    fun all(): List<Party> = db.documentsQueries.selectParties("SUPPLIER").executeAsList()
    fun byId(id: String): Party? = db.documentsQueries.selectParty(id).executeAsOneOrNull()

    fun add(name: String, phone: String?, notes: String?, userId: String): Result<String> {
        val n = name.trim()
        if (n.isEmpty()) return Result.failure(IllegalArgumentException("Indica el nombre del proveedor"))
        if (all().any { it.name.equals(n, true) }) return Result.failure(IllegalArgumentException("Ese proveedor ya existe"))
        val now = clock()
        val id = newId()
        db.documentsQueries.insertParty(id, "SUPPLIER", n, phone?.trim()?.ifBlank { null }, null, null, notes?.trim()?.ifBlank { null }, now, now, deviceCode)
        audit(userId, "SUPPLIER_ADDED", id, n)
        return Result.success(id)
    }

    fun update(id: String, name: String, phone: String?, notes: String?, userId: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "Indica el nombre del proveedor"
        if (all().any { it.id != id && it.name.equals(n, true) }) return "Ese proveedor ya existe"
        db.documentsQueries.updateParty(n, phone?.trim()?.ifBlank { null }, notes?.trim()?.ifBlank { null }, clock(), id)
        audit(userId, "SUPPLIER_UPDATED", id, n)
        return null
    }

    /** Se quita de la lista; sus compras y órdenes se conservan. */
    fun remove(id: String, userId: String) {
        db.documentsQueries.softDeleteParty(clock(), id)
        audit(userId, "SUPPLIER_REMOVED", id, null)
    }

    /** Entradas (compras) recibidas de este proveedor. */
    fun purchases(id: String, limit: Long = 50): List<Document> = db.documentsQueries.purchasesOfSupplier(id, limit).executeAsList()

    /** Productos que ha suministrado, con lo comprado y el último costo. */
    fun productsSupplied(id: String): List<Triple<String, Long, Long>> =
        purchases(id).filter { it.status == "CONFIRMED" }.flatMap { db.documentsQueries.linesWithProduct(it.id).executeAsList() }
            .groupBy { it.product_name }
            .map { (name, lines) -> Triple(name, lines.sumOf { it.qty_milli }, lines.first().unit_cost_cents) }
            .sortedByDescending { it.second }

    private fun audit(userId: String, action: String, id: String, details: String?) =
        db.auditQueries.insert(newId(), clock(), userId, action, "party", id, details, deviceCode)
}

/** Línea de una orden nueva: cantidad pedida (milésimas) y costo esperado (céntimos). */
data class OrderLineInput(val productId: String, val qtyMilli: Long, val unitCostCents: Long)

/**
 * Órdenes de compra: lo que se pide a un proveedor. Se reciben total o parcialmente; cada
 * recepción es una entrada (compra) al almacén enlazada con la orden.
 */
class PurchaseOrderService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)

    fun list(limit: Long = 100): List<Purchase_order> = db.purchasingQueries.orders(limit).executeAsList()
    fun pending(): List<Purchase_order> = list(500).filter { it.status == "OPEN" || it.status == "PARTIAL" }
    fun byId(id: String): Purchase_order? = db.purchasingQueries.orderById(id).executeAsOneOrNull()
    fun lines(orderId: String) = db.purchasingQueries.orderLines(orderId).executeAsList()

    /** «OC-01-0001» (con el número del dispositivo si ya se sincronizó). */
    fun number(order: Purchase_order): String {
        val device = db.syncQueries.selectDevice(order.origin_device).executeAsOneOrNull()?.number
        return "OC" + (device?.let { "-" + it.toString().padStart(2, '0') } ?: "") + "-" + order.number.toString().padStart(4, '0')
    }

    fun totalOf(orderId: String): Long = lines(orderId).sumOf { it.qty_milli * it.unit_cost_cents / Qty.ONE }

    fun create(supplierId: String?, locationId: String, expectedOn: String?, notes: String?, lines: List<OrderLineInput>, userId: String): Result<String> {
        if (lines.isEmpty()) return Result.failure(IllegalArgumentException("Añade al menos un producto"))
        if (lines.any { it.qtyMilli <= 0 }) return Result.failure(IllegalArgumentException("Todas las cantidades deben ser mayores que cero"))
        return db.transactionWithResult {
            val now = clock()
            db.documentsQueries.ensureSequence(SEQUENCE)
            db.documentsQueries.incrementSequence(SEQUENCE)
            val number = db.documentsQueries.currentSequence(SEQUENCE).executeAsOne()
            val id = newId()
            db.purchasingQueries.insertOrder(id, number, supplierId, locationId, expectedOn, notes?.trim()?.ifBlank { null }, userId, now, now, deviceCode)
            lines.forEachIndexed { i, l ->
                db.purchasingQueries.insertOrderLine(newId(), id, (i + 1).toLong(), l.productId, l.qtyMilli, l.unitCostCents, now, now, deviceCode)
            }
            db.auditQueries.insert(newId(), now, userId, "PURCHASE_ORDER_CREATED", "purchase_order", id, null, deviceCode)
            Result.success(id)
        }
    }

    /**
     * Recibe mercancía de la orden: [received] = línea de la orden → cantidad recibida ahora.
     * Crea una entrada (compra) al almacén con los costos de la orden y actualiza lo pendiente.
     */
    fun receive(orderId: String, received: Map<String, Long>, userId: String): OperationResult {
        val order = byId(orderId) ?: return OperationResult.Failed("La orden no existe")
        if (order.status == "RECEIVED" || order.status == "CANCELLED") return OperationResult.Failed("Esta orden ya está cerrada")
        val lines = lines(orderId)
        val now = received.filterValues { it > 0 }
        if (now.isEmpty()) return OperationResult.Failed("Indica lo que llegó")
        now.forEach { (lineId, qty) ->
            val l = lines.firstOrNull { it.id == lineId } ?: return OperationResult.Failed("Línea desconocida")
            val pendingQty = l.qty_milli - l.received_milli
            if (qty > pendingQty) return OperationResult.Failed("De «${l.product_name}» faltan por recibir ${Quantities.format(pendingQty)} ${l.unit_abbr}")
        }
        return db.transactionWithResult {
            val r = operations.post(
                DocumentType.PURCHASE, userId,
                now.map { (lineId, qty) -> val l = lines.first { it.id == lineId }; OperationLine(l.product_id, qty, l.unit_cost_cents) },
                toLocationId = order.location_id, partyId = order.supplier_id,
                notes = "Recepción de la orden ${number(order)}",
            )
            if (r !is OperationResult.Done) rollback(r)
            val t = clock()
            db.documentsQueries.setPurchaseOrder(orderId, t, r.documentId)
            now.forEach { (lineId, qty) -> db.purchasingQueries.addReceived(qty, t, lineId) }
            val complete = lines(orderId).all { it.received_milli >= it.qty_milli }
            db.purchasingQueries.setOrderStatus(if (complete) "RECEIVED" else "PARTIAL", t, orderId)
            db.auditQueries.insert(newId(), t, userId, "PURCHASE_ORDER_RECEIVED", "purchase_order", orderId, r.number, deviceCode)
            r
        }
    }

    fun cancel(orderId: String, userId: String): String? {
        val order = byId(orderId) ?: return "La orden no existe"
        if (order.status == "RECEIVED" || order.status == "CANCELLED") return "Esta orden ya está cerrada"
        val now = clock()
        db.purchasingQueries.setOrderStatus("CANCELLED", now, orderId)
        db.auditQueries.insert(newId(), now, userId, "PURCHASE_ORDER_CANCELLED", "purchase_order", orderId, null, deviceCode)
        return null
    }

    /** Entradas que recibieron esta orden. */
    fun receptions(orderId: String): List<Document> =
        db.documentsQueries.documentsOfTypes(listOf(DocumentType.PURCHASE.name), 500).executeAsList().filter { it.purchase_order_id == orderId }

    companion object {
        const val SEQUENCE = "PURCHASE_ORDER"
    }
}
