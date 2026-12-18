package com.example.colmado.ui.ventas.mostrador

import com.example.colmado.data.Qty
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.example.colmado.data.PaymentInput
import com.example.colmado.data.PaymentMethod as DbPayment

/**
 * Estado de la venta en curso del mostrador. El catálogo y las existencias salen de la base de
 * datos ([store]); al cobrar, la venta se registra como documento y descuenta las existencias del área.
 */
class MostradorViewModel(private val store: MostradorStore?, private val userId: String?) : ViewModel() {
    var products by mutableStateOf(store?.catalog() ?: emptyList())
        private set
    val pointOfSale = store?.locationName ?: "Sin área de venta"

    /** Categorías con productos, para los filtros (id, nombre). */
    val categories by derivedStateOf {
        products.mapNotNull { p -> p.categoryId?.let { it to (p.categoryName ?: "") } }.distinct().sortedBy { it.second }
    }

    // Filtros del catálogo
    var query by mutableStateOf("")
    var category by mutableStateOf<String?>(null)
    var onlyFavorites by mutableStateOf(false)
    var onlyAvailable by mutableStateOf(false)

    // Venta en curso
    val cart = mutableStateListOf<CartLine>()
    var discountPct by mutableStateOf(0)
    var payment by mutableStateOf(PaymentMethod.Efectivo)
    var receivedText by mutableStateOf("")

    /** Cliente al que se fía (id, nombre). */
    var customer by mutableStateOf<Pair<String, String>?>(null)

    /** Caja abierta del área: sin ella no se vende. Puede abrirla otro móvil y llegar por la sincronización. */
    var cashOpen by mutableStateOf(store?.openCash() != null)
        private set

    val suspended = mutableStateListOf<SuspendedSale>()
    var message by mutableStateOf<String?>(null)

    /** No quedan sueltos de un producto, pero sí cajas en el área: se ofrece desagregar una. */
    var unbundleOffer by mutableStateOf<Pair<Product, com.example.colmado.data.UnbundleInfo>?>(null)
    var lastSale by mutableStateOf<CompletedSale?>(null)

    private var nextSuspendedId = 1

    val filtered by derivedStateOf {
        val q = query.trim().lowercase()
        products.filter { p ->
            (category == null || p.categoryId == category) &&
                (!onlyFavorites || p.favorite) &&
                (!onlyAvailable || !p.soldOut) &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.barcode.contains(q))
        }
    }

    val subtotal by derivedStateOf { cart.sumOf { it.totalCents } }
    val discount by derivedStateOf { subtotal * discountPct / 100 }
    /** Importe de la mercancía (sin recargo). */
    val goods by derivedStateOf { subtotal - discount }
    val received by derivedStateOf { parseMoney(receivedText) }

    /** Parte pagada por transferencia (la que lleva recargo). */
    private val transferPart by derivedStateOf {
        when (payment) {
            PaymentMethod.Transferencia -> goods
            PaymentMethod.Mixto -> received?.let { (goods - it).coerceAtLeast(0) } ?: goods
            else -> 0L
        }
    }

    /** Comprobante de la transferencia (opcional): código que da el banco y teléfono de quien transfirió. */
    var transferCodeText by mutableStateOf("")
    var transferPhoneText by mutableStateOf("")

    /** ¿Hay una parte pagada por transferencia? Entonces se piden su código y el teléfono. */
    val needsTransferProof by derivedStateOf { transferPart > 0 }
    // Opcionales: vacíos valen; si se escriben, deben ser válidos
    val transferCodeOk by derivedStateOf { transferCodeText.isBlank() || com.example.colmado.data.TransferProof.code(transferCodeText) != null }
    val transferPhoneOk by derivedStateOf { transferPhoneText.isBlank() || com.example.colmado.data.TransferProof.phone(transferPhoneText) != null }

    /** Recargo por pagar con transferencia: lo paga el cliente y se suma al total. */
    val surcharge by derivedStateOf { if (transferPart > 0) store?.transferSurcharge(transferPart) ?: 0 else 0L }
    val surchargePct: String get() = store?.surchargeBp()?.let { bp -> (bp / 100).toString() + (bp % 100).takeIf { it > 0 }?.let { ",${it.toString().padStart(2, '0').trimEnd('0')}" }.orEmpty() } ?: "0"
    val total by derivedStateOf { goods + surcharge }

    /** Lo que el cliente debe transferir, con el recargo (transferencia o la parte de un pago mixto). */
    val transferAmount by derivedStateOf { if (transferPart > 0) transferPart + surcharge else 0L }

    /** Pago mixto con más efectivo que el importe de la compra. */
    val cashExceeds by derivedStateOf { payment == PaymentMethod.Mixto && (received ?: 0) > goods }
    /** Productos distintos en la venta. */
    val itemCount by derivedStateOf { cart.size }

    /** Cambio a devolver (efectivo) o lo que se paga por transferencia, con recargo (mixto). */
    val change by derivedStateOf {
        when (payment) {
            PaymentMethod.Efectivo -> received?.let { it - total }
            PaymentMethod.Mixto -> received?.let { transferPart + surcharge }
            else -> null
        }
    }

    val canCharge by derivedStateOf {
        store != null && userId != null && cashOpen && cart.isNotEmpty() && when (payment) {
            PaymentMethod.Efectivo -> (received ?: -1) >= total
            PaymentMethod.Mixto -> (received ?: -1) in 0..goods
            PaymentMethod.Fiado -> customer != null
            else -> true
        } && (!needsTransferProof || (transferCodeOk && transferPhoneOk))
    }

    /** Abre la caja del área con el fondo inicial indicado. */
    fun openCash(openingText: String) {
        val s = store ?: return
        val cents = if (openingText.isBlank()) 0L else parseMoney(openingText) ?: run { message = "El fondo no es un importe válido"; return }
        s.openCash(cents, userId ?: return).fold(
            onSuccess = { cashOpen = true; message = "Caja abierta con ${cents.money()}" },
            onFailure = { message = it.message; cashOpen = s.openCash() != null },
        )
    }

    fun customers() = store?.customers() ?: emptyList()

    fun addCustomer(name: String): Boolean {
        val s = store ?: return false
        return s.addCustomer(name, userId ?: return false).fold(
            onSuccess = { id -> customer = id to name.trim(); true },
            onFailure = { message = it.message; false },
        )
    }

    private fun allowsNegative() = store?.allowsNegativeStock() == true

    /** Cantidad del producto en la venta, en milésimas. */
    fun qtyOf(product: Product): Long = cart.firstOrNull { it.product.id == product.id }?.qtyMilli ?: 0

    /**
     * Un toque en la tarjeta agrega una unidad, respetando las existencias del área. Si queda menos de una
     * unidad (p. ej. 0,5 lb de arroz), se agrega todo lo que queda.
     */
    fun add(product: Product) {
        // Productos cargados sin precio (p. ej. del catálogo del mercado cubano): primero hay que ponérselo
        if (product.priceCents <= 0) {
            message = "«${product.name}» no tiene precio. Pónselo en Almacén › Productos."
            return
        }
        val i = cart.indexOfFirst { it.product.id == product.id }
        val inCart = if (i < 0) 0L else cart[i].qtyMilli
        var step = Qty.ONE
        if (inCart + Qty.ONE > product.stockMilli && !allowsNegative()) {
            val left = product.stockMilli - inCart
            if (left > 0) {
                // Queda menos de una unidad (p. ej. 0,5 lb de arroz): se vende todo lo que queda
                step = left
                message = "Quedaba ${com.example.colmado.data.Quantities.format(left)} ${product.unit} de ${product.name}: se agregó todo lo que queda"
            } else {
                // Sin sueltos: si en el área queda una caja de la que salen, se ofrece desagregarla
                store?.unbundleOffer(product.id)?.let { unbundleOffer = product to it; return }
                message = if (product.soldOut) "${product.name} está agotado"
                else "Ya está en la venta todo lo que hay de ${product.name} (${product.stockText} ${product.unit})"
                return
            }
        }
        if (i < 0) cart.add(CartLine(product, step)) else cart[i] = cart[i].copy(qtyMilli = cart[i].qtyMilli + step)
    }

    /**
     * Cantidad escrita a mano (p. ej. 1,5 lb o 120 unidades). No pasa de lo que hay en el área, salvo que
     * se permita vender sin existencias. Devuelve la cantidad que quedó en la venta.
     */
    fun setQty(product: Product, qtyMilli: Long): Long {
        val i = cart.indexOfFirst { it.product.id == product.id }
        if (i < 0 || qtyMilli <= 0) return qtyOf(product)
        val allowed = if (allowsNegative() || qtyMilli <= product.stockMilli) qtyMilli else {
            message = "Solo hay ${product.stockText} ${product.unit} de ${product.name}"
            product.stockMilli
        }
        if (allowed <= 0) return qtyOf(product)
        cart[i] = cart[i].copy(qtyMilli = allowed)
        return allowed
    }

    /** Desagrega una caja en el área y añade el suelto a la venta. */
    fun confirmUnbundle() {
        val (product, info) = unbundleOffer ?: return
        unbundleOffer = null
        val s = store ?: return
        val user = userId ?: return
        when (val r = s.unbundleOne(info, user)) {
            is com.example.colmado.data.OperationResult.Done -> {
                reload()
                products.firstOrNull { it.id == product.id }?.let { add(it) }
                message = "Desagregada 1 ${info.boxUnit} (${r.number}): ${com.example.colmado.data.Quantities.format(info.unitsMilli)} ${info.looseUnit} más de ${product.name}"
            }
            is com.example.colmado.data.OperationResult.Failed -> message = r.message
        }
    }

    /** Se puede sumar mientras quede algo en el área (si queda menos de una unidad, se suma lo que queda). */
    fun canIncrease(line: CartLine) = line.qtyMilli < line.product.stockMilli || allowsNegative()

    fun decrement(product: Product) {
        val i = cart.indexOfFirst { it.product.id == product.id }
        if (i < 0) return
        if (cart[i].qtyMilli <= Qty.ONE) cart.removeAt(i) else cart[i] = cart[i].copy(qtyMilli = cart[i].qtyMilli - Qty.ONE)
    }

    fun remove(product: Product) {
        cart.removeAll { it.product.id == product.id }
    }

    fun clearCart() {
        cart.clear()
        discountPct = 0
        receivedText = ""
        customer = null
        transferCodeText = ""
        transferPhoneText = ""
    }

    /**
     * Lector de códigos USB (o el que «teclea» el código): si lo escrito en el buscador es justo el
     * código de barras de un producto, se añade a la venta y se limpia el buscador.
     */
    fun onTyped(text: String) {
        query = text
        val code = text.trim()
        if (code.length >= 6 && products.any { it.barcode == code }) {
            onBarcode(code)
            query = ""
        }
    }

    /** Código leído con la cámara: añade el producto al carrito. Devuelve true para seguir escaneando. */
    fun onBarcode(code: String): Boolean {
        val product = products.firstOrNull { it.barcode.isNotEmpty() && it.barcode == code }
        if (product == null) {
            message = "No hay ningún producto con el código $code"
            return false
        }
        val before = qtyOf(product)
        add(product)
        if (qtyOf(product) == before) return false // agotado: se avisa y se para
        message = "${product.name} · ${com.example.colmado.data.Quantities.format(qtyOf(product))} en la venta"
        return true
    }

    /** Vuelve a leer productos y existencias (p. ej. tras recibir mercancía del dueño). */
    fun reload() {
        store?.let { s ->
            cashOpen = s.openCash() != null
            val fresh = s.catalog()
            products = fresh
            // El carrito conserva las cantidades pero con los datos nuevos del producto
            cart.indices.forEach { i -> fresh.firstOrNull { it.id == cart[i].product.id }?.let { cart[i] = cart[i].copy(product = it) } }
        }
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

    /** Cobra: registra la venta en la base de datos (descuenta existencias) y muestra el comprobante. */
    fun charge() {
        if (!canCharge) return
        val s = store ?: return
        val cash = received
        val code = com.example.colmado.data.TransferProof.code(transferCodeText)
        val phone = com.example.colmado.data.TransferProof.phone(transferPhoneText)
        fun transfer(amount: Long) = PaymentInput(DbPayment.TRANSFER, amount, surchargeCents = surcharge, reference = code, payerPhone = phone)
        val payments = when (payment) {
            PaymentMethod.Efectivo -> listOf(PaymentInput(DbPayment.CASH, total, receivedCents = cash, changeCents = cash?.let { it - total }))
            PaymentMethod.Transferencia -> listOf(transfer(total))
            PaymentMethod.Tarjeta -> listOf(PaymentInput(DbPayment.CARD, total))
            PaymentMethod.Fiado -> listOf(PaymentInput(DbPayment.CREDIT, total))
            PaymentMethod.Mixto -> listOfNotNull(
                cash?.takeIf { it > 0 }?.let { PaymentInput(DbPayment.CASH, it, receivedCents = it, changeCents = 0) },
                (transferPart + surcharge).takeIf { it > 0 }?.let { transfer(it) },
            )
        }
        val proof = (code to phone).takeIf { needsTransferProof }
        val fiadoA = customer?.takeIf { payment == PaymentMethod.Fiado }
        s.sell(userId!!, cart.toList(), discount, payments, fiadoA?.first).fold(
            onSuccess = { number ->
                lastSale = CompletedSale(
                    number = number,
                    lines = cart.toList(),
                    subtotalCents = subtotal,
                    discountCents = discount,
                    surchargeCents = surcharge,
                    totalCents = total,
                    method = payment,
                    cashCents = if (payment == PaymentMethod.Efectivo || payment == PaymentMethod.Mixto) cash else null,
                    changeCents = if (payment == PaymentMethod.Efectivo) change else null,
                    customerName = fiadoA?.second,
                    transferCode = proof?.first,
                    transferPhone = proof?.second,
                )
                clearCart()
                payment = PaymentMethod.Efectivo
                reload()
            },
            onFailure = { e -> message = e.message ?: "No se pudo registrar la venta"; reload() },
        )
    }
}
