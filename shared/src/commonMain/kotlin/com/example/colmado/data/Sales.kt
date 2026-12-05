package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Document
import com.example.colmado.db.Payment
import com.example.colmado.db.SaleLinesBetween

/** Una venta con todo lo que hace falta para listarla, buscarla y mostrar su detalle. */
data class SaleRecord(
    val doc: Document,
    val number: String,
    val sellerId: String,
    val seller: String,
    val area: String,
    val lines: List<SaleLinesBetween>,
    val payments: List<Payment>,
) {
    val cancelled: Boolean get() = doc.status == "CANCELLED"
    val units: Long get() = lines.sumOf { it.qty_milli }
    val methods: Set<PaymentMethod> get() = payments.mapNotNull { p -> PaymentMethod.entries.firstOrNull { it.name == p.method } }.toSet()
}

/** Resumen de un grupo de ventas (solo cuentan las confirmadas; las anuladas, aparte). */
data class SalesSummary(
    val count: Int,
    val totalCents: Long,
    val byMethod: Map<PaymentMethod, Long>,
    val discountCents: Long,
    val surchargeCents: Long,
    val cancelledCount: Int,
    val cancelledCents: Long,
) {
    val averageCents: Long get() = if (count == 0) 0 else totalCents / count
}

data class TopProduct(val productId: String, val name: String, val unit: String, val qtyMilli: Long, val totalCents: Long)

/** Ventas realizadas: listas por período y área, resumen, productos más vendidos, comprobante y anulación. */
class SalesService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)

    /** Ventas entre [fromMillis] (incl.) y [toMillis] (excl.), de [locationId] o de todas las áreas. */
    fun sales(fromMillis: Long, toMillis: Long, locationId: String? = null): List<SaleRecord> {
        val docs = db.documentsQueries.salesBetween(fromMillis, toMillis, locationId).executeAsList()
        if (docs.isEmpty()) return emptyList()
        val payments = db.documentsQueries.salePaymentsBetween(fromMillis, toMillis).executeAsList().groupBy { it.document_id }
        val lines = db.documentsQueries.saleLinesBetween(fromMillis, toMillis).executeAsList().groupBy { it.document_id }
        val users = HashMap<String, String>()
        val areas = HashMap<String, String>()
        return docs.map { d ->
            SaleRecord(
                doc = d,
                number = operations.number(d),
                sellerId = d.user_id,
                seller = users.getOrPut(d.user_id) { operations.userName(d.user_id) },
                area = d.location_from_id?.let { id -> areas.getOrPut(id) { operations.locationName(id) } } ?: "—",
                lines = lines[d.id].orEmpty(),
                payments = payments[d.id].orEmpty(),
            )
        }
    }

    /** Una venta concreta (para su detalle). */
    fun sale(documentId: String): SaleRecord? {
        val doc = db.documentsQueries.selectDocument(documentId).executeAsOneOrNull() ?: return null
        return sales(doc.created_at, doc.created_at + 1, doc.location_from_id).firstOrNull { it.doc.id == documentId }
    }

    fun summary(sales: List<SaleRecord>): SalesSummary {
        val ok = sales.filterNot { it.cancelled }
        val byMethod = ok.flatMap { it.payments }
            .groupBy { p -> PaymentMethod.entries.firstOrNull { it.name == p.method } ?: PaymentMethod.OTHER }
            .mapValues { (_, list) -> list.sumOf { it.amount_cents } }
        return SalesSummary(
            count = ok.size,
            totalCents = ok.sumOf { it.doc.total_cents },
            byMethod = byMethod,
            discountCents = ok.sumOf { it.doc.discount_cents },
            surchargeCents = ok.sumOf { it.doc.surcharge_cents },
            cancelledCount = sales.count { it.cancelled },
            cancelledCents = sales.filter { it.cancelled }.sumOf { it.doc.total_cents },
        )
    }

    /** Productos más vendidos (por importe) entre las ventas confirmadas. */
    fun topProducts(sales: List<SaleRecord>, limit: Int = 5): List<TopProduct> =
        sales.filterNot { it.cancelled }.flatMap { it.lines }
            .groupBy { it.product_id }
            .map { (id, l) -> TopProduct(id, l.first().product_name, l.first().unit_abbr, l.sumOf { it.qty_milli }, l.sumOf { it.total_cents }) }
            .sortedByDescending { it.totalCents }
            .take(limit)

    /** Anula una venta: devuelve las existencias al área y la marca como anulada (solo el administrador). */
    fun cancel(documentId: String, userId: String, reason: String): OperationResult {
        val doc = db.documentsQueries.selectDocument(documentId).executeAsOneOrNull() ?: return OperationResult.Failed("La venta no existe")
        if (doc.type != DocumentType.SALE.name) return OperationResult.Failed("No es una venta")
        val user = db.usersQueries.selectById(userId).executeAsOneOrNull()
        if (user?.role != UserRole.ADMIN.name) return OperationResult.Failed("Solo el administrador puede anular ventas")
        return operations.cancel(documentId, userId, reason)
    }

    /** Comprobante en texto, para compartir (p. ej. por WhatsApp). */
    fun receiptText(sale: SaleRecord, business: String?, formatDate: (Long) -> String): String = buildString {
        business?.let { appendLine(it) }
        appendLine("Comprobante ${sale.number}${if (sale.cancelled) " (ANULADO)" else ""}")
        appendLine(formatDate(sale.doc.created_at) + " · " + sale.area)
        appendLine("Atendió: ${sale.seller}")
        appendLine("--------------------------------")
        sale.lines.forEach { l ->
            appendLine("${l.product_name}")
            appendLine("  ${Quantities.format(l.qty_milli)} ${l.unit_abbr} × ${money(l.unit_price_cents)} = ${money(l.total_cents)}")
        }
        appendLine("--------------------------------")
        if (sale.doc.discount_cents > 0) appendLine("Descuento: -${money(sale.doc.discount_cents)}")
        if (sale.doc.surcharge_cents > 0) appendLine("Recargo por transferencia: +${money(sale.doc.surcharge_cents)}")
        appendLine("TOTAL: ${money(sale.doc.total_cents)}")
        sale.payments.forEach { p ->
            val label = PaymentLabels.of(p.method)
            append("$label: ${money(p.amount_cents)}")
            p.received_cents?.let { r -> if (r != p.amount_cents) append(" (recibido ${money(r)}, cambio ${money(p.change_cents ?: 0)})") }
            appendLine()
        }
        append("¡Gracias por su compra!")
    }

    private fun money(c: Long): String {
        val abs = if (c < 0) -c else c
        val units = (abs / 100).toString().reversed().chunked(3).joinToString(",").reversed()
        return (if (c < 0) "-" else "") + "$" + units + "." + (abs % 100).toString().padStart(2, '0')
    }
}

object PaymentLabels {
    fun of(method: String): String = when (method) {
        "CASH" -> "Efectivo"
        "TRANSFER" -> "Transferencia"
        "CARD" -> "Tarjeta"
        "CREDIT" -> "Fiado"
        else -> "Otro"
    }
}
