package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/**
 * Una fila del IPV: lo que había al abrir la caja, lo que entró, lo vendido y lo que queda.
 * [otherMilli]: otros movimientos del turno (mermas, ajustes, traslados a otra área…), para que
 * siempre se cumpla Inicial + Entradas − Ventas + Otros = Final.
 */
data class IpvRow(
    val productId: String,
    val name: String,
    val unit: String,
    val priceCents: Long,
    val openingMilli: Long,
    val entriesMilli: Long,
    val salesMilli: Long,
    val otherMilli: Long,
    val finalMilli: Long,
    /**
     * Lo vendido a cada precio, en el orden en que se vendió. Si el precio cambió durante el turno hay
     * más de uno; sin ventas está vacío.
     */
    val prices: List<IpvPrice> = emptyList(),
) {
    val totalMilli: Long get() = openingMilli + entriesMilli
    /** Hubo ventas a más de un precio en el turno. */
    val priceChanged: Boolean get() = prices.size > 1
    /** Importe de lo vendido, cada unidad al precio al que se vendió. */
    val amountCents: Long get() = if (prices.isEmpty()) salesMilli * priceCents / Qty.ONE else prices.sumOf { it.amountCents }
}

/** Lo vendido de un producto a un mismo precio durante el turno. */
data class IpvPrice(val priceCents: Long, val salesMilli: Long) {
    val amountCents: Long get() = salesMilli * priceCents / Qty.ONE
}

/** IPV de un turno (una caja de un área de venta), listo para exportar. */
data class IpvReport(
    val business: String?,
    val area: String,
    val openedBy: String,
    val openedAt: Long,
    val closedBy: String?,
    val closedAt: Long?,
    val rows: List<IpvRow>,
    /** Total vendido según la caja (con descuentos y recargos aplicados). */
    val cashSalesCents: Long,
) {
    val amountCents: Long get() = rows.sumOf { it.amountCents }
    val hasOther: Boolean get() = rows.any { it.otherMilli != 0L }
    /** Diferencia entre el importe de lo vendido y lo cobrado (descuentos y recargos por transferencia). */
    val differenceCents: Long get() = cashSalesCents - amountCents
}

/**
 * Calcula el IPV con los movimientos de inventario del área durante el turno, así cuadra siempre
 * con las existencias: la existencia inicial es la de ahora menos todo lo movido desde que se
 * abrió la caja (vale también en los equipos que reciben los datos por la sincronización).
 */
class IpvService(private val db: ColmadoDatabase, private val deviceCode: String) {
    // La desagregación cuenta como entrada para el suelto (la baja de la caja va en «Otros»)
    private val receiving = setOf(DocumentType.ISSUE.name, DocumentType.TRANSFER.name, DocumentType.RECEIPT.name, DocumentType.PURCHASE.name, DocumentType.UNBUNDLE.name)

    fun of(sessionId: String, business: String? = null): IpvReport? {
        val s = db.cashQueries.sessionById(sessionId).executeAsOneOrNull() ?: return null
        val ops = OperationsService(db, deviceCode)
        val products = ProductService(db, deviceCode).all().associateBy { it.id }
        val area = s.location_id
        val now = db.stockQueries.productsWithStock(area).executeAsList().associate { it.id to it.qty_milli }
        val moves = db.movementsQueries.locationMovementsSince(area, s.opened_at).executeAsList()
        val end = s.closed_at ?: Long.MAX_VALUE
        val inTurn = moves.filter { it.created_at < end }

        val ids = (now.keys + moves.map { it.product_id }).toSet()
        val rows = ids.mapNotNull { id ->
            val all = moves.filter { it.product_id == id }
            val turn = inTurn.filter { it.product_id == id }
            val opening = (now[id] ?: 0) - all.sumOf { it.qty_delta_milli }
            val entries = turn.filter { it.qty_delta_milli > 0 && it.type in receiving }.sumOf { it.qty_delta_milli }
            // Ventas netas: lo vendido menos lo devuelto (en buen estado) por los clientes
            val sales = -turn.filter { it.type == DocumentType.SALE.name || it.type == DocumentType.SALE_RETURN.name }.sumOf { it.qty_delta_milli }
            val final = opening + turn.sumOf { it.qty_delta_milli }
            val other = final - (opening + entries - sales)
            if (opening == 0L && entries == 0L && sales == 0L && final == 0L) return@mapNotNull null
            val p = products[id]
            // Ventas (menos devoluciones) agrupadas por el precio al que se cobraron
            val byPrice = LinkedHashMap<Long, Long>()
            turn.filter { it.type == DocumentType.SALE.name || it.type == DocumentType.SALE_RETURN.name }.forEach { m ->
                val price = m.unit_price_cents ?: p?.price_cents ?: 0
                byPrice[price] = (byPrice[price] ?: 0) - m.qty_delta_milli
            }
            val prices = byPrice.filterValues { it != 0L }.map { (price, qty) -> IpvPrice(price, qty) }
            IpvRow(id, p?.name ?: "Producto", p?.unit_abbr ?: "", prices.singleOrNull()?.priceCents ?: p?.price_cents ?: 0, opening, entries, sales, other, final, prices)
        }.sortedBy { it.name.lowercase() }

        return IpvReport(
            business = business,
            area = ops.locationName(area),
            openedBy = ops.userName(s.user_id),
            openedAt = s.opened_at,
            closedBy = s.closed_by?.let { ops.userName(it) },
            closedAt = s.closed_at,
            rows = rows,
            cashSalesCents = CashService(db, deviceCode).summary(sessionId)?.salesCents ?: 0,
        )
    }
}
