package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/**
 * Un movimiento de un producto en el área: una venta, una devolución, lo que llegó, una merma…
 * [deltaMilli] > 0 entra al área; < 0 sale. En las ventas, [unitPriceCents] es el precio cobrado.
 */
data class ProductMove(
    val at: Long,
    val documentId: String,
    val number: String,
    val type: String,
    val label: String,
    val user: String,
    val deltaMilli: Long,
    val unitPriceCents: Long?,
    /** Formas de pago de la venta (Efectivo, Transferencia…); vacío si no es una venta. */
    val methods: List<String>,
    val cancelled: Boolean,
) {
    val isSale: Boolean get() = type == DocumentType.SALE.name
    val isReturn: Boolean get() = type == DocumentType.SALE_RETURN.name
    /** Importe de la venta (o lo devuelto, en negativo), al precio cobrado. */
    val amountCents: Long get() = if ((isSale || isReturn) && unitPriceCents != null) -deltaMilli * unitPriceCents / Qty.ONE else 0
}

/**
 * Historial de un producto en un área entre [from] y [to]: lo que había al empezar, lo que entró, lo
 * vendido, lo devuelto por los clientes, el resto de salidas (mermas, ajustes, envíos…) y lo que quedó,
 * con todos los movimientos. Siempre se cumple: Inicial + Entradas − Vendido + Devuelto ± Otros = Final.
 */
data class ProductHistory(
    val productId: String,
    val name: String,
    val unit: String,
    val from: Long,
    val to: Long,
    val openingMilli: Long,
    val entriesMilli: Long,
    val soldMilli: Long,
    val returnedMilli: Long,
    val otherMilli: Long,
    val finalMilli: Long,
    val moves: List<ProductMove>,
) {
    /** Importe vendido (menos lo devuelto), cada unidad a su precio. */
    val salesCents: Long get() = moves.sumOf { it.amountCents }
    val salesCount: Int get() = moves.filter { it.isSale && it.deltaMilli < 0 }.map { it.documentId }.distinct().size
}

/** Historial de un producto en el área de venta, por turno de caja o por fechas (Área de Venta). */
class ProductHistoryService(private val db: ColmadoDatabase, private val deviceCode: String) {
    // Lo que entra al área (igual que en el IPV); la desagregación cuenta como entrada para el suelto
    private val receiving = setOf(DocumentType.ISSUE.name, DocumentType.TRANSFER.name, DocumentType.RECEIPT.name, DocumentType.PURCHASE.name, DocumentType.UNBUNDLE.name)

    /** Historial de [productId] en [areaId] entre [from] (incl.) y [to] (excl.). */
    fun of(productId: String, areaId: String, from: Long, to: Long): ProductHistory? {
        val product = ProductService(db, deviceCode).all().firstOrNull { it.id == productId } ?: return null
        val ops = OperationsService(db, deviceCode)
        // Existencia de ahora (también si el producto está desactivado)
        val now = ops.stockOf(productId, areaId)
        val since = db.movementsQueries.locationMovementsSince(areaId, from).executeAsList().filter { it.product_id == productId }
        val inRange = since.filter { it.created_at < to }
        // Lo que había al empezar: lo de ahora menos todo lo que se movió desde entonces
        val opening = now - since.sumOf { it.qty_delta_milli }
        val final = opening + inRange.sumOf { it.qty_delta_milli }
        val entries = inRange.filter { it.qty_delta_milli > 0 && it.type in receiving }.sumOf { it.qty_delta_milli }
        val sold = -inRange.filter { it.type == DocumentType.SALE.name }.sumOf { it.qty_delta_milli }
        val returned = inRange.filter { it.type == DocumentType.SALE_RETURN.name }.sumOf { it.qty_delta_milli }
        val other = final - (opening + entries - sold + returned)

        val docs = HashMap<String, com.example.colmado.db.Document?>()
        val users = HashMap<String, String>()
        val moves = inRange.map { m ->
            val doc = docs.getOrPut(m.document_id) { db.documentsQueries.selectDocument(m.document_id).executeAsOneOrNull() }
            val type = DocumentType.entries.firstOrNull { it.name == m.type }
            val methods = if (m.type == DocumentType.SALE.name) {
                db.documentsQueries.paymentsOf(m.document_id).executeAsList().map { PaymentLabels.of(it.method) }.distinct()
            } else emptyList()
            ProductMove(
                at = m.created_at,
                documentId = m.document_id,
                number = doc?.let { ops.number(it) } ?: "—",
                type = m.type,
                label = when {
                    // Una venta anulada devuelve la mercancía con un movimiento de entrada en el mismo documento
                    m.type == DocumentType.SALE.name && m.qty_delta_milli > 0 -> "Anulación de venta"
                    m.qty_delta_milli > 0 && m.type == DocumentType.TRANSFER.name -> "Transferencia recibida"
                    m.qty_delta_milli < 0 && m.type == DocumentType.TRANSFER.name -> "Transferencia enviada"
                    m.qty_delta_milli > 0 && m.type == DocumentType.ISSUE.name -> "Recibido del almacén"
                    else -> type?.label ?: m.type
                },
                user = users.getOrPut(m.user_id) { ops.userName(m.user_id) },
                deltaMilli = m.qty_delta_milli,
                unitPriceCents = m.unit_price_cents ?: if (m.type == DocumentType.SALE.name) product.price_cents else null,
                methods = methods,
                cancelled = doc?.status == "CANCELLED",
            )
        }
        return ProductHistory(productId, product.name, product.unit_abbr, from, to, opening, entries, sold, returned, other, final, moves)
    }

    /** Productos que se han movido alguna vez en el área (para elegir), del más reciente al más antiguo. */
    fun productsOfArea(areaId: String): List<Pair<String, String>> {
        val products = ProductService(db, deviceCode).all().associateBy { it.id }
        val moved = db.movementsQueries.locationMovementsSince(areaId, 0).executeAsList().map { it.product_id }.distinct()
        return moved.mapNotNull { id -> products[id]?.let { id to it.name } }.sortedBy { it.second.lowercase() }
    }
}

/** Lo vendido de un producto en un turno, a un mismo precio (pestaña «Productos vendidos» del cierre). */
data class SoldProduct(
    val productId: String,
    val name: String,
    val unit: String,
    val priceCents: Long,
    val qtyMilli: Long,
    val sales: Int,
    val amountCents: Long,
)

object ShiftProducts {
    /**
     * Productos vendidos en las ventas [sales] (las anuladas no cuentan): una fila por producto y precio,
     * de más a menos importe. [method] filtra por forma de pago (una venta mixta cuenta en las dos).
     */
    fun of(sales: List<SaleRecord>, sellerId: String? = null, method: PaymentMethod? = null): List<SoldProduct> =
        sales.asSequence()
            .filterNot { it.cancelled }
            .filter { sellerId == null || it.sellerId == sellerId }
            .filter { method == null || method in it.methods }
            .flatMap { s -> s.lines.map { s.doc.id to it } }
            .groupBy { (_, l) -> l.product_id to l.unit_price_cents }
            .map { (key, list) ->
                val first = list.first().second
                SoldProduct(
                    productId = key.first, name = first.product_name, unit = first.unit_abbr, priceCents = key.second,
                    qtyMilli = list.sumOf { it.second.qty_milli }, sales = list.map { it.first }.distinct().size,
                    amountCents = list.sumOf { it.second.total_cents },
                )
            }
            .sortedWith(compareByDescending<SoldProduct> { it.amountCents }.thenBy { it.name.lowercase() })
}
