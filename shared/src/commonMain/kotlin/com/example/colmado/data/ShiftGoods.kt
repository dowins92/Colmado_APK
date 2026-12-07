package com.example.colmado.data

import com.example.colmado.db.Cash_session
import com.example.colmado.db.ColmadoDatabase

/** Un producto con su cantidad (milésimas de la unidad). */
data class GoodsLine(val productId: String, val name: String, val unit: String, val qtyMilli: Long)

/** Una entrega recibida en el área durante el turno (salida del almacén, transferencia o entrada directa). */
data class GoodsReception(
    val documentId: String,
    val number: String,
    val kind: String,
    val from: String,
    val by: String,
    val at: Long,
    val lines: List<GoodsLine>,
)

/** Lo del turno de un producto: lo que había al abrir y lo que llegó después. */
data class GoodsProduct(val productId: String, val name: String, val unit: String, val openingMilli: Long, val receivedMilli: Long) {
    val totalMilli: Long get() = openingMilli + receivedMilli
}

/**
 * La mercancía de un turno (una caja del área de venta): la existencia al abrir la caja y todo lo
 * que el área fue recibiendo hasta el cierre (o hasta ahora, si sigue abierta).
 */
data class ShiftGoods(
    val session: Cash_session,
    val area: String,
    val openedBy: String,
    val opening: List<GoodsLine>,
    val receptions: List<GoodsReception>,
    val products: List<GoodsProduct>,
    /** Transferencias hacia el área que aún no se han recibido. */
    val pending: List<GoodsReception>,
) {
    val open: Boolean get() = session.closed_at == null
    val receivedUnits: Long get() = receptions.sumOf { r -> r.lines.sumOf { it.qtyMilli } }
}

/**
 * Calcula la mercancía de cada turno a partir de los movimientos de inventario: la existencia al
 * abrir es la de ahora menos lo que se movió desde entonces, así que vale para cualquier turno,
 * también en los equipos que reciben los datos por la sincronización.
 */
class ShiftGoodsService(private val db: ColmadoDatabase, private val deviceCode: String) {
    private val operations = OperationsService(db, deviceCode)

    /** Documentos que hacen llegar mercancía al área. */
    private val receiving = setOf(DocumentType.ISSUE.name, DocumentType.TRANSFER.name, DocumentType.RECEIPT.name, DocumentType.PURCHASE.name)

    /** Turnos de un área, el más reciente primero. */
    fun sessions(locationId: String, limit: Long = 30): List<Cash_session> =
        CashService(db, deviceCode).sessions(500).filter { it.location_id == locationId }.take(limit.toInt())

    fun of(sessionId: String): ShiftGoods? {
        val s = db.cashQueries.sessionById(sessionId).executeAsOneOrNull() ?: return null
        val area = s.location_id
        val products = ProductService(db, deviceCode).all().associateBy { it.id }
        fun line(id: String, qty: Long) = GoodsLine(id, products[id]?.name ?: "Producto", products[id]?.unit_abbr ?: "", qty)

        val now = db.stockQueries.productsWithStock(area).executeAsList().associate { it.id to it.qty_milli }
        val moves = db.movementsQueries.locationMovementsSince(area, s.opened_at).executeAsList()
        // Existencia al abrir = la de ahora − todo lo que se movió en el área desde que se abrió la caja
        val movedSince = moves.groupBy { it.product_id }.mapValues { (_, l) -> l.sumOf { it.qty_delta_milli } }
        val opening = (now.keys + movedSince.keys).associateWith { (now[it] ?: 0) - (movedSince[it] ?: 0) }

        val end = s.closed_at ?: Long.MAX_VALUE
        val received = moves.filter { it.created_at < end && it.qty_delta_milli > 0 && it.type in receiving }
        val receptions = received.groupBy { it.document_id }.map { (docId, l) ->
            val doc = db.documentsQueries.selectDocument(docId).executeAsOne()
            GoodsReception(
                documentId = docId,
                number = operations.number(doc),
                kind = kindOf(doc.type),
                from = fromOf(doc.type, doc.location_from_id),
                by = operations.userName(doc.user_id),
                at = l.minOf { it.created_at },
                lines = l.groupBy { it.product_id }.map { (pid, pl) -> line(pid, pl.sumOf { it.qty_delta_milli }) }.sortedBy { it.name.lowercase() },
            )
        }.sortedBy { it.at }

        val receivedBy = received.groupBy { it.product_id }.mapValues { (_, l) -> l.sumOf { it.qty_delta_milli } }
        val summary = (opening.filterValues { it > 0 }.keys + receivedBy.keys).map { id ->
            GoodsProduct(id, products[id]?.name ?: "Producto", products[id]?.unit_abbr ?: "", (opening[id] ?: 0).coerceAtLeast(0), receivedBy[id] ?: 0)
        }.sortedWith(compareBy({ it.receivedMilli == 0L }, { it.name.lowercase() }))

        val pending = if (s.closed_at != null) emptyList() else operations.pendingTransfers().filter { it.location_to_id == area }.map { doc ->
            GoodsReception(
                doc.id, operations.number(doc), "Transferencia por recibir", fromOf(doc.type, doc.location_from_id), operations.userName(doc.user_id), doc.created_at,
                operations.lines(doc.id).map { GoodsLine(it.product_id, it.product_name, it.unit_abbr, it.qty_milli) },
            )
        }

        return ShiftGoods(
            session = s,
            area = operations.locationName(area),
            openedBy = operations.userName(s.user_id),
            opening = opening.filterValues { it > 0 }.map { (id, q) -> line(id, q) }.sortedBy { it.name.lowercase() },
            receptions = receptions,
            products = summary,
            pending = pending,
        )
    }

    private fun kindOf(type: String) = when (type) {
        DocumentType.ISSUE.name -> "Salida del almacén"
        DocumentType.TRANSFER.name -> "Transferencia recibida"
        else -> "Entrada directa"
    }

    private fun fromOf(type: String, fromId: String?) =
        if (fromId != null) operations.locationName(fromId) else if (type == DocumentType.PURCHASE.name) "Proveedor" else "Entrada al área"
}
