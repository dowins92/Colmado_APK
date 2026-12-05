package com.example.colmado.ui.ventas.mostrador

import com.example.colmado.data.BusinessSettings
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

    fun allowsNegativeStock(): Boolean = warehouse.allowNegativeStock()

    /** Recargo por pagar con transferencia, en centésimas de punto (10 % = 1000). */
    fun surchargeBp(): Long = settings.transferSurchargeBp()
    fun transferSurcharge(amountCents: Long): Long = settings.transferSurcharge(amountCents)

    fun catalog(): List<Product> {
        val units = warehouse.units().associateBy { it.id }
        val categories = warehouse.categories().associateBy { it.id }
        return db.stockQueries.productsWithStock(locationId).executeAsList().map { p ->
            val categoryName = p.category_id?.let { categories[it]?.name }
            val (shape, color) = productArt(p.image_path, categoryName)
            Product(
                id = p.id, name = p.name, unit = units[p.unit_id]?.abbreviation ?: "und.",
                priceCents = p.price_cents, stock = (p.qty_milli / Qty.ONE).toInt(),
                categoryId = p.category_id, categoryName = categoryName,
                barcode = p.barcode ?: "", favorite = p.favorite == 1L, shape = shape, color = color,
                costCents = p.cost_cents, minStock = (p.min_stock_milli / Qty.ONE).toInt(),
            )
        }
    }

    /** Registra la venta; devuelve el número del comprobante o el motivo por el que no se pudo. */
    fun sell(userId: String, lines: List<CartLine>, discountCents: Long, payments: List<PaymentInput>): Result<String> {
        val input = DocumentInput(
            type = DocumentType.SALE, userId = userId,
            lines = lines.map { LineInput(it.product.id, Qty.units(it.qty), unitPriceCents = it.product.priceCents, unitCostCents = it.product.costCents) },
            fromLocationId = locationId, discountCents = discountCents, payments = payments,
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
