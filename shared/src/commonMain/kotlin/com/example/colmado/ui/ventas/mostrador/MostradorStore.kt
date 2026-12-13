package com.example.colmado.ui.ventas.mostrador

import com.example.colmado.data.BusinessSettings
import com.example.colmado.data.CashService
import com.example.colmado.data.CustomerService
import com.example.colmado.data.PaymentMethod as DbPaymentMethod
import com.example.colmado.data.DocumentInput
import com.example.colmado.data.DocumentType
import com.example.colmado.data.InventoryService
import com.example.colmado.data.LineInput
import com.example.colmado.data.OperationsService
import com.example.colmado.data.PaymentInput
import com.example.colmado.data.PostResult
import com.example.colmado.data.Qty
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.ui.almacen.productArt

/**
 * Datos del Mostrador para un área de venta: el catálogo con las existencias del área y el
 * registro de cada venta como documento (venta + líneas + pagos + movimientos), en una transacción.
 */
class MostradorStore(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    val locationId: String,
    val locationName: String,
) {
    private val warehouse = WarehouseSettings(db, deviceCode)
    private val settings = BusinessSettings(db, deviceCode)
    private val inventory = InventoryService(db, deviceCode, allowNegativeStock = warehouse::allowNegativeStock)
    private val operations = OperationsService(db, deviceCode)
    private val cash = CashService(db, deviceCode)
    private val customers = CustomerService(db, deviceCode)

    /** Clientes para fiar: id, nombre y lo que deben ya. */
    fun customers(): List<Triple<String, String, Long>> = customers.balances().map { Triple(it.party.id, it.party.name, it.debtCents) }
    fun addCustomer(name: String, userId: String): Result<String> = customers.add(name, null, null, userId)

    /** Caja abierta del área (puede haberla abierto otro móvil: llega por la sincronización). */
    fun openCash() = cash.openAt(locationId)
    fun openCash(openingCents: Long, userId: String): Result<String> = cash.open(locationId, openingCents, userId)

    fun allowsNegativeStock(): Boolean = warehouse.allowNegativeStock()

    // ---- Desagregación (v14): si no quedan sueltos, se puede abrir una caja del área

    private val unbundler = com.example.colmado.data.UnbundleService(db, deviceCode)

    /** La caja de la que sale [productId] si en esta área queda al menos una; si no, null. */
    fun unbundleOffer(productId: String): com.example.colmado.data.UnbundleInfo? =
        unbundler.boxOf(productId)?.takeIf { operations.stockOf(it.boxId, locationId) >= com.example.colmado.data.Qty.ONE }

    /** Desagrega una caja en esta área (documento DES-…). */
    fun unbundleOne(info: com.example.colmado.data.UnbundleInfo, userId: String): com.example.colmado.data.OperationResult =
        unbundler.unbundle(locationId, info.boxId, com.example.colmado.data.Qty.ONE, userId)

    /** Recargo por pagar con transferencia, en centésimas de punto (10 % = 1000). */
    fun surchargeBp(): Long = settings.transferSurchargeBp()
    fun transferSurcharge(amountCents: Long): Long = settings.transferSurcharge(amountCents)

    fun catalog(): List<Product> {
        val units = warehouse.units().associateBy { it.id }
        val categories = warehouse.categories().associateBy { it.id }
        // Solo lo que ha llegado alguna vez a esta área (lo recién creado o cargado del catálogo no
        // aparece como «agotado» hasta que se le dé salida al área); también el suelto de una caja que hay aquí
        val present = db.stockQueries.stockRows().executeAsList().filter { it.location_id == locationId }.map { it.product_id }.toSet()
        val all = db.stockQueries.catalogWithStock(locationId).executeAsList()
        val loose = all.filter { it.id in present && it.unbundle_into_id != null }.mapNotNull { it.unbundle_into_id }.toSet()
        return all.filter { it.id in present || it.id in loose }.map { p ->
            val categoryName = p.category_id?.let { categories[it]?.name }
            val (shape, color) = productArt(p.image_path, categoryName)
            Product(
                id = p.id, name = p.name, unit = units[p.unit_id]?.abbreviation ?: "und.",
                priceCents = p.price_cents, stockMilli = p.qty_milli,
                categoryId = p.category_id, categoryName = categoryName,
                barcode = p.barcode ?: "", favorite = p.favorite == 1L, shape = shape, color = color,
                costCents = p.cost_cents, minStockMilli = p.min_stock_milli, decimals = units[p.unit_id]?.allows_decimals == 1L,
            )
        }
    }

    /** Registra la venta; devuelve el número del comprobante o el motivo por el que no se pudo. */
    fun sell(userId: String, lines: List<CartLine>, discountCents: Long, payments: List<PaymentInput>, customerId: String? = null): Result<String> {
        val session = openCash() ?: return Result.failure(IllegalStateException("La caja de $locationName está cerrada. Ábrela para vender."))
        if (payments.any { it.method == DbPaymentMethod.CREDIT } && customerId == null) {
            return Result.failure(IllegalArgumentException("Para fiar, elige el cliente"))
        }
        val input = DocumentInput(
            type = DocumentType.SALE, userId = userId,
            lines = lines.map { LineInput(it.product.id, it.qtyMilli, unitPriceCents = it.product.priceCents, unitCostCents = it.product.costCents) },
            fromLocationId = locationId, discountCents = discountCents, payments = payments,
            partyId = customerId, cashSessionId = session.id,
        )
        return when (val r = inventory.post(input)) {
            is PostResult.Posted -> Result.success(operations.number(operations.document(r.documentId)!!))
            is PostResult.InsufficientStock -> {
                val name = lines.firstOrNull { it.product.id == r.productId }?.product?.name ?: "un producto"
                Result.failure(IllegalStateException("No queda suficiente «$name» en $locationName (hay ${r.availableMilli / Qty.ONE})"))
            }
            is PostResult.Invalid -> Result.failure(IllegalStateException(r.reason))
        }
    }
}
