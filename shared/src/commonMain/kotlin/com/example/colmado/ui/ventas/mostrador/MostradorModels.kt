package com.example.colmado.ui.ventas.mostrador

import androidx.compose.ui.graphics.Color
import com.example.colmado.ui.components.ProductShape
import kotlin.math.roundToLong

/** Producto a la venta en el área (importes en céntimos; existencias en milésimas de su unidad). */
data class Product(
    val id: String,
    val name: String,
    val unit: String,
    val priceCents: Long,
    val stockMilli: Long,
    val categoryId: String?,
    val categoryName: String?,
    val barcode: String,
    val favorite: Boolean,
    val shape: ProductShape,
    val color: Color,
    val costCents: Long = 0,
    val minStockMilli: Long = 5_000,
    /** La unidad admite decimales (kg, lb, L…): se puede vender 1,5. */
    val decimals: Boolean = false,
) {
    val lowStock get() = stockMilli in 1..maxOf(minStockMilli, 1_000)
    val soldOut get() = stockMilli <= 0
    /** Existencia para mostrar: «24», «3,5». */
    val stockText: String get() = com.example.colmado.data.Quantities.format(stockMilli)
}

/** Una línea de la venta: la cantidad en milésimas de la unidad (1,5 lb = 1500). */
data class CartLine(val product: Product, val qtyMilli: Long) {
    val totalCents get() = product.priceCents * qtyMilli / 1_000
    val qtyText: String get() = com.example.colmado.data.Quantities.format(qtyMilli)
}

enum class PaymentMethod(val label: String) {
    Efectivo("Efectivo"),
    Transferencia("Transferencia"),
    Tarjeta("Tarjeta"),
    Mixto("Mixto"),
    Fiado("Fiado"),
}

/** Venta suspendida para atender a otro cliente. */
data class SuspendedSale(val id: Int, val lines: List<CartLine>, val discountPct: Int) {
    val totalCents get() = lines.sumOf { it.totalCents } * (100 - discountPct) / 100
    val items get() = lines.size
}

/** Resultado de un cobro, para mostrar el comprobante. [number] es el del documento (VEN-02-0001). */
data class CompletedSale(
    val number: String,
    val lines: List<CartLine>,
    val subtotalCents: Long,
    val discountCents: Long,
    val surchargeCents: Long,
    val totalCents: Long,
    val method: PaymentMethod,
    val cashCents: Long?,
    val changeCents: Long?,
    /** Cliente al que se le fió (solo en ventas fiadas). */
    val customerName: String? = null,
    /** Transferencia: código del banco y teléfono de quien transfirió. */
    val transferCode: String? = null,
    val transferPhone: String? = null,
)

/** 300000 → "$3,000.00" */
fun Long.money(): String {
    val abs = if (this < 0) -this else this
    val sign = if (this < 0) "-" else ""
    val units = (abs / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return sign + "\$" + units + "." + (abs % 100).toString().padStart(2, '0')
}

/** "12,5" o "12.50" → 1250 céntimos; null si no es un número válido. */
fun parseMoney(text: String): Long? {
    val clean = text.trim().replace(',', '.')
    if (clean.isEmpty()) return null
    val value = clean.toDoubleOrNull() ?: return null
    if (value < 0) return null
    return (value * 100).roundToLong()
}

/** Comprobante para imprimir o compartir, a partir de la venta recién cobrada. */
fun CompletedSale.receipt(business: String?, area: String, seller: String?, date: String): com.example.colmado.data.Receipt {
    val m = com.example.colmado.data.Receipt.Companion::money
    return com.example.colmado.data.Receipt(
        business = business,
        number = number,
        date = date,
        headerLines = listOfNotNull(area, seller?.let { "Atendió: $it" }, customerName?.let { "Cliente: $it" }),
        items = lines.map { l -> com.example.colmado.data.ReceiptItem(l.product.name, "${l.qtyText} ${l.product.unit} × ${m(l.product.priceCents)}", m(l.totalCents)) },
        rows = buildList {
            if (discountCents > 0) add(com.example.colmado.data.ReceiptRow("Descuento", "-" + m(discountCents)))
            if (surchargeCents > 0) add(com.example.colmado.data.ReceiptRow("Recargo transferencia", "+" + m(surchargeCents)))
            add(com.example.colmado.data.ReceiptRow("TOTAL", m(totalCents), strong = true))
            add(com.example.colmado.data.ReceiptRow("Forma de pago", method.label))
            cashCents?.let { add(com.example.colmado.data.ReceiptRow("Efectivo recibido", m(it))) }
            changeCents?.let { add(com.example.colmado.data.ReceiptRow("Cambio", m(it))) }
        },
    )
}
