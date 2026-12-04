package com.example.colmado.ui.ventas.mostrador

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/**
 * Estado de la venta en curso del mostrador.
 * Por ahora trabaja en memoria con el catálogo de ejemplo; al llegar SQLite, el cobro será
 * una transacción (venta + líneas + pago + movimientos de inventario del almacén del punto de venta).
 */
class MostradorViewModel : ViewModel() {
    val products = MockCatalog.products
    val pointOfSale = "Área de venta 1"

    // Filtros del catálogo
    var query by mutableStateOf("")
    var category by mutableStateOf<ProductCategory?>(null)
    var onlyFavorites by mutableStateOf(false)
    var onlyAvailable by mutableStateOf(false)

    // Venta en curso
    val cart = mutableStateListOf<CartLine>()
    var discountPct by mutableStateOf(0)
    var payment by mutableStateOf(PaymentMethod.Efectivo)
    var receivedText by mutableStateOf("")

    val suspended = mutableStateListOf<SuspendedSale>()
    var message by mutableStateOf<String?>(null)
    var lastSale by mutableStateOf<CompletedSale?>(null)

    private var nextSaleNumber = 1001
    private var nextSuspendedId = 1

    val filtered by derivedStateOf {
        val q = query.trim().lowercase()
        products.filter { p ->
            (category == null || p.category == category) &&
                (!onlyFavorites || p.favorite) &&
                (!onlyAvailable || !p.soldOut) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.barcode.contains(q))
        }
    }

    val subtotal by derivedStateOf { cart.sumOf { it.totalCents } }
    val discount by derivedStateOf { subtotal * discountPct / 100 }
    val total by derivedStateOf { subtotal - discount }
    val itemCount by derivedStateOf { cart.sumOf { it.qty } }
    val received by derivedStateOf { parseMoney(receivedText) }

    /** Cambio a devolver (efectivo) o resto a pagar por transferencia (mixto). */
    val change by derivedStateOf {
        when (payment) {
            PaymentMethod.Efectivo -> received?.let { it - total }
            PaymentMethod.Mixto -> received?.let { total - it }
            else -> null
        }
    }

    val canCharge by derivedStateOf {
        cart.isNotEmpty() && when (payment) {
            PaymentMethod.Efectivo -> (received ?: -1) >= total
            PaymentMethod.Mixto -> (received ?: -1) in 0..total
            else -> true
        }
    }

    fun qtyOf(product: Product) = cart.firstOrNull { it.product.id == product.id }?.qty ?: 0

    /** Un toque en la tarjeta agrega una unidad, respetando las existencias. */
    fun add(product: Product) {
        if (product.soldOut) {
            message = "${product.name} está agotado"
            return
        }
        val i = cart.indexOfFirst { it.product.id == product.id }
        when {
            i < 0 -> cart.add(CartLine(product, 1))
            cart[i].qty < product.stock -> cart[i] = cart[i].copy(qty = cart[i].qty + 1)
            else -> message = "Solo hay ${product.stock} ${product.unit} de ${product.name}"
        }
    }

    fun decrement(product: Product) {
        val i = cart.indexOfFirst { it.product.id == product.id }
        if (i < 0) return
        if (cart[i].qty <= 1) cart.removeAt(i) else cart[i] = cart[i].copy(qty = cart[i].qty - 1)
    }

    fun remove(product: Product) {
        cart.removeAll { it.product.id == product.id }
    }

    fun clearCart() {
        cart.clear()
        discountPct = 0
        receivedText = ""
    }

    fun scanBarcode() {
        message = "Lector de códigos de barras: disponible próximamente"
    }

    /** Aparca la venta actual para atender a otro cliente. */
    fun suspendSale() {
        if (cart.isEmpty()) return
        suspended.add(SuspendedSale(nextSuspendedId++, cart.toList(), discountPct))
        clearCart()
        message = "Venta puesta en espera"
    }

    /** Recupera una venta en espera; si hay otra en curso, la aparca primero. */
    fun resume(sale: SuspendedSale) {
        if (cart.isNotEmpty()) suspendSale()
        suspended.remove(sale)
        cart.addAll(sale.lines)
        discountPct = sale.discountPct
        message = "Venta en espera #${sale.id} recuperada"
    }

    fun charge() {
        if (!canCharge) return
        lastSale = CompletedSale(
            number = nextSaleNumber++,
            lines = cart.toList(),
            subtotalCents = subtotal,
            discountCents = discount,
            totalCents = total,
            method = payment,
            cashCents = if (payment == PaymentMethod.Efectivo || payment == PaymentMethod.Mixto) received else null,
            changeCents = if (payment == PaymentMethod.Efectivo) change else null,
        )
        clearCart()
        payment = PaymentMethod.Efectivo
    }
}
