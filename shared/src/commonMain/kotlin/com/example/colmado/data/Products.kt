package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.ProductsFull

/** Datos editables de un producto. Importes en céntimos; el mínimo en milésimas de la unidad. */
data class ProductInput(
    val name: String,
    val categoryId: String?,
    val unitId: String,
    val barcode: String?,
    val costCents: Long,
    val priceCents: Long,
    val minStockMilli: Long,
    val favorite: Boolean,
    /** Dibujo del producto: «art:Forma:RRGGBB» (ver [ProductArtKey]). */
    val art: String?,
)

/** Dibujo de un producto guardado en `image_path`, sin necesidad de fotos: forma y color. */
object ProductArtKey {
    fun encode(shape: String, colorHex: String) = "art:$shape:${colorHex.removePrefix("#").uppercase()}"

    /** (forma, color RRGGBB) o null si no es un dibujo. */
    fun decode(value: String?): Pair<String, String>? {
        val parts = value?.split(':') ?: return null
        return if (parts.size == 3 && parts[0] == "art") parts[1] to parts[2] else null
    }
}

/** Alta, edición y baja de productos del catálogo. */
class ProductService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    fun all(): List<ProductsFull> = db.catalogQueries.productsFull().executeAsList()

    fun byId(id: String) = db.catalogQueries.selectProductById(id).executeAsOneOrNull()

    fun totalStock(id: String): Long = db.stockQueries.totalOf(id).executeAsOne() ?: 0

    fun create(input: ProductInput, userId: String): Result<String> {
        validate(input, excludeId = null)?.let { return Result.failure(IllegalArgumentException(it)) }
        val now = clock()
        val id = newId()
        db.transaction {
            db.catalogQueries.insertProduct(
                id, input.name.trim(), input.categoryId, input.unitId, input.barcode?.trim()?.ifBlank { null },
                input.costCents, input.priceCents, input.minStockMilli, null, if (input.favorite) 1 else 0, input.art,
                now, now, deviceCode,
            )
            audit(userId, "PRODUCT_CREATED", id, input.name.trim())
        }
        return Result.success(id)
    }

    fun update(id: String, input: ProductInput, userId: String): String? {
        validate(input, excludeId = id)?.let { return it }
        val before = byId(id) ?: return "El producto no existe"
        val now = clock()
        db.transaction {
            db.catalogQueries.updateProduct(
                input.name.trim(), input.categoryId, input.unitId, input.barcode?.trim()?.ifBlank { null },
                input.costCents, input.priceCents, input.minStockMilli, if (input.favorite) 1 else 0, input.art, now, id,
            )
            val detail = if (before.price_cents != input.priceCents) "precio ${before.price_cents.money()} → ${input.priceCents.money()}" else input.name.trim()
            audit(userId, if (before.price_cents != input.priceCents) "PRICE_CHANGED" else "PRODUCT_UPDATED", id, detail)
        }
        return null
    }

    /** Desactivar no borra: el producto deja de venderse pero su historial se conserva. */
    fun setActive(id: String, active: Boolean, userId: String) {
        db.catalogQueries.setProductActive(if (active) 1 else 0, clock(), id)
        audit(userId, if (active) "PRODUCT_ENABLED" else "PRODUCT_DISABLED", id, null)
    }

    private fun validate(input: ProductInput, excludeId: String?): String? {
        if (input.name.isBlank()) return "El nombre es obligatorio"
        if (input.priceCents < 0 || input.costCents < 0) return "Los importes no pueden ser negativos"
        if (input.minStockMilli < 0) return "El mínimo no puede ser negativo"
        val code = input.barcode?.trim()?.ifBlank { null }
        if (code != null) {
            val other = db.catalogQueries.selectProductByBarcode(code).executeAsOneOrNull()
            if (other != null && other.id != excludeId) return "El código $code ya lo tiene «${other.name}»"
        }
        return null
    }

    private fun audit(userId: String, action: String, id: String, details: String?) =
        db.auditQueries.insert(newId(), clock(), userId, action, "product", id, details, deviceCode)

    private fun Long.money(): String = "${this / 100}.${(this % 100).toString().padStart(2, '0')}"
}
