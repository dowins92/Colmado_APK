package com.example.colmado.data

import com.example.colmado.db.Adjustment_reason
import com.example.colmado.db.Category
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.db.Unit as MeasureUnit

/**
 * Nomencladores: listas predefinidas para que el usuario elija con un toque en vez de escribir.
 * Al instalar se cargan los más comunes; el resto se ofrece como sugerencia al añadir.
 */
object Nomenclators {
    data class UnitDef(val name: String, val abbreviation: String, val decimals: Boolean)
    data class ReasonDef(val name: String, val direction: ReasonDirection)
    data class CurrencyDef(val code: String, val name: String, val symbol: String)

    val units = listOf(
        UnitDef("Unidad", "und.", false), UnitDef("Kilogramo", "kg", true), UnitDef("Libra", "lb", true),
        UnitDef("Litro", "L", true), UnitDef("Paquete", "paq.", false), UnitDef("Caja", "caja", false),
        UnitDef("Gramo", "g", true), UnitDef("Onza", "oz", true), UnitDef("Mililitro", "ml", true),
        UnitDef("Galón", "gal", true), UnitDef("Docena", "doc.", false), UnitDef("Botella", "bot.", false),
        UnitDef("Lata", "lata", false), UnitDef("Bolsa", "bolsa", false), UnitDef("Pomo", "pomo", false),
        UnitDef("Saco", "saco", false), UnitDef("Metro", "m", true), UnitDef("Par", "par", false),
    )

    /** Cuántas de [units] se crean al instalar (el resto quedan como sugerencias). */
    const val DEFAULT_UNITS = 6

    val categories = listOf(
        "Bebidas", "Alimentos", "Lácteos", "Limpieza", "Higiene",
        "Cárnicos", "Embutidos", "Granos", "Enlatados", "Confituras", "Panadería",
        "Frutas y vegetales", "Bebidas alcohólicas", "Cigarros y tabacos", "Congelados",
        "Condimentos", "Pastas", "Aceites", "Útiles del hogar", "Otros",
    )
    const val DEFAULT_CATEGORIES = 5

    val reasons = listOf(
        ReasonDef("Merma", ReasonDirection.OUT), ReasonDef("Rotura o daño", ReasonDirection.OUT),
        ReasonDef("Producto vencido", ReasonDirection.OUT), ReasonDef("Robo o faltante", ReasonDirection.OUT),
        ReasonDef("Consumo interno", ReasonDirection.OUT), ReasonDef("Error de conteo", ReasonDirection.BOTH),
        ReasonDef("Sobrante", ReasonDirection.IN), ReasonDef("Donación o regalo", ReasonDirection.OUT),
        ReasonDef("Degustación", ReasonDirection.OUT), ReasonDef("Plaga o contaminación", ReasonDirection.OUT),
        ReasonDef("Devolución de cliente en mal estado", ReasonDirection.OUT), ReasonDef("Error de registro", ReasonDirection.BOTH),
    )
    const val DEFAULT_REASONS = 7

    val currencies = listOf(
        CurrencyDef("USD", "Dólar estadounidense", "US$"), CurrencyDef("EUR", "Euro", "€"),
        CurrencyDef("MLC", "Moneda libremente convertible", "MLC"), CurrencyDef("CAD", "Dólar canadiense", "C$"),
        CurrencyDef("MXN", "Peso mexicano", "MX$"), CurrencyDef("GBP", "Libra esterlina", "£"),
        CurrencyDef("CHF", "Franco suizo", "CHF"), CurrencyDef("CNY", "Yuan chino", "¥"),
        CurrencyDef("RUB", "Rublo ruso", "₽"), CurrencyDef("BRL", "Real brasileño", "R$"),
    )

    /** Prefijos de numeración por defecto. */
    val prefixes = mapOf(
        DocumentType.SALE to "VEN", DocumentType.SALE_RETURN to "DEV", DocumentType.PURCHASE to "COM",
        DocumentType.RECEIPT to "ENT", DocumentType.ISSUE to "SAL", DocumentType.INTERNAL_USE to "CON",
        DocumentType.SHRINKAGE to "MER", DocumentType.SUPPLIER_RETURN to "DPR", DocumentType.TRANSFER to "TRA",
        DocumentType.ADJUSTMENT to "AJU", DocumentType.PHYSICAL_COUNT to "CFI", DocumentType.PRODUCTION to "PRO", DocumentType.UNBUNDLE to "DES",
    )
}

/** Hacia dónde mueve el stock un motivo de ajuste. */
enum class ReasonDirection(val label: String) {
    IN("Suma existencias"), OUT("Resta existencias"), BOTH("Suma o resta"),
}

/** Cómo se valora el inventario para reportes y ganancias. */
enum class CostingMethod(val label: String, val description: String) {
    AVERAGE("Costo promedio", "Promedia el costo de cada compra. Recomendado: suaviza los cambios de precio."),
    LAST("Último costo", "Usa el costo de la compra más reciente."),
}

/** Configuración de almacén: nomencladores (unidades, categorías, motivos), reglas de stock y numeración. */
class WarehouseSettings(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    // ------------------------------------------------------------ Unidades

    fun units(): List<MeasureUnit> = db.catalogQueries.selectUnits().executeAsList()

    /** Unidades del nomenclador que aún no existen (para añadirlas con un toque). */
    fun suggestedUnits() = Nomenclators.units.filter { def -> units().none { it.name.equals(def.name, true) } }

    fun addUnit(name: String, abbreviation: String, decimals: Boolean, userId: String): String? {
        val n = name.trim(); val a = abbreviation.trim()
        if (n.isEmpty() || a.isEmpty()) return "Indica el nombre y la abreviatura"
        if (units().any { it.name.equals(n, true) }) return "La unidad «$n» ya existe"
        val now = clock()
        val id = newId()
        db.catalogQueries.insertUnit(id, n, a, if (decimals) 1 else 0, now, now, deviceCode)
        audit(userId, "UNIT_ADDED", "unit", id, n)
        return null
    }

    fun updateUnit(id: String, name: String, abbreviation: String, decimals: Boolean, userId: String): String? {
        val n = name.trim(); val a = abbreviation.trim()
        if (n.isEmpty() || a.isEmpty()) return "Indica el nombre y la abreviatura"
        if (units().any { it.id != id && it.name.equals(n, true) }) return "La unidad «$n» ya existe"
        db.catalogQueries.updateUnit(n, a, if (decimals) 1 else 0, clock(), id)
        audit(userId, "UNIT_UPDATED", "unit", id, n)
        return null
    }

    fun deleteUnit(id: String, userId: String): String? {
        val used = db.catalogQueries.productsWithUnit(id).executeAsOne()
        if (used > 0) return "No se puede quitar: la usan $used productos"
        if (units().size <= 1) return "Debe quedar al menos una unidad"
        db.catalogQueries.softDeleteUnit(clock(), id)
        audit(userId, "UNIT_REMOVED", "unit", id, null)
        return null
    }

    // ------------------------------------------------------------ Categorías

    fun categories(): List<Category> = db.catalogQueries.selectCategories().executeAsList()

    fun suggestedCategories() = Nomenclators.categories.filter { def -> categories().none { it.name.equals(def, true) } }

    fun addCategory(name: String, userId: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "Indica el nombre de la categoría"
        if (categories().any { it.name.equals(n, true) }) return "La categoría «$n» ya existe"
        val now = clock()
        val id = newId()
        db.catalogQueries.insertCategory(id, n, null, now, now, deviceCode)
        audit(userId, "CATEGORY_ADDED", "category", id, n)
        return null
    }

    fun renameCategory(id: String, name: String, userId: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "Indica el nombre de la categoría"
        if (categories().any { it.id != id && it.name.equals(n, true) }) return "La categoría «$n» ya existe"
        db.catalogQueries.renameCategory(n, clock(), id)
        audit(userId, "CATEGORY_RENAMED", "category", id, n)
        return null
    }

    fun deleteCategory(id: String, userId: String): String? {
        val used = db.catalogQueries.productsInCategory(id).executeAsOne()
        if (used > 0) return "No se puede quitar: tiene $used productos. Cámbialos de categoría primero."
        db.catalogQueries.softDeleteCategory(clock(), id)
        audit(userId, "CATEGORY_REMOVED", "category", id, null)
        return null
    }

    // ------------------------------------------------------------ Motivos de ajuste

    fun reasons(): List<Adjustment_reason> = db.adjustmentReasonsQueries.selectReasons().executeAsList()
    fun activeReasons() = reasons().filter { it.active == 1L }

    fun suggestedReasons() = Nomenclators.reasons.filter { def -> reasons().none { it.name.equals(def.name, true) } }

    fun addReason(name: String, direction: ReasonDirection, userId: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "Indica el motivo"
        if (reasons().any { it.name.equals(n, true) }) return "El motivo «$n» ya existe"
        val now = clock()
        val id = newId()
        db.adjustmentReasonsQueries.insertReason(id, n, direction.name, now, now, deviceCode)
        audit(userId, "REASON_ADDED", "adjustment_reason", id, n)
        return null
    }

    fun updateReason(id: String, name: String, direction: ReasonDirection, userId: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "Indica el motivo"
        if (reasons().any { it.id != id && it.name.equals(n, true) }) return "El motivo «$n» ya existe"
        db.adjustmentReasonsQueries.updateReason(n, direction.name, clock(), id)
        audit(userId, "REASON_UPDATED", "adjustment_reason", id, n)
        return null
    }

    /** Los motivos no se borran (los usan documentos antiguos): se desactivan. */
    fun setReasonActive(id: String, active: Boolean, userId: String) {
        db.adjustmentReasonsQueries.setReasonActive(if (active) 1 else 0, clock(), id)
        audit(userId, if (active) "REASON_ENABLED" else "REASON_DISABLED", "adjustment_reason", id, null)
    }

    // ------------------------------------------------------------ Reglas de existencias

    fun allowNegativeStock(): Boolean = get(KEY_NEGATIVE) == "1"
    fun setAllowNegativeStock(allow: Boolean, userId: String) = put(KEY_NEGATIVE, if (allow) "1" else "0", userId)

    /** Stock mínimo que se propone al crear un producto, en milésimas. */
    fun defaultMinStockMilli(): Long = get(KEY_MIN_STOCK)?.toLongOrNull() ?: 0
    fun setDefaultMinStockMilli(milli: Long, userId: String): String? {
        if (milli < 0) return "El mínimo no puede ser negativo"
        put(KEY_MIN_STOCK, milli.toString(), userId)
        return null
    }

    fun transferRequiresConfirmation(): Boolean = get(KEY_TRANSFER_CONFIRM) == "1"
    fun setTransferRequiresConfirmation(on: Boolean, userId: String) = put(KEY_TRANSFER_CONFIRM, if (on) "1" else "0", userId)

    fun costingMethod(): CostingMethod = CostingMethod.entries.firstOrNull { it.name == get(KEY_COSTING) } ?: CostingMethod.AVERAGE
    fun setCostingMethod(method: CostingMethod, userId: String) = put(KEY_COSTING, method.name, userId)

    // ------------------------------------------------------------ Margen (v13)

    /** Margen mínimo sobre el costo (centésimas de %): por debajo, el producto sale en Alertas. 0 = sin aviso. */
    fun minMarginBp(): Long = get(KEY_MIN_MARGIN)?.toLongOrNull() ?: 0

    /** Margen con el que se calcula el precio sugerido (si no se indicó, el mínimo). */
    fun targetMarginBp(): Long = get(KEY_TARGET_MARGIN)?.toLongOrNull()?.takeIf { it > 0 } ?: minMarginBp()

    fun setMargins(minBp: Long, targetBp: Long, userId: String): String? {
        if (minBp !in 0..100_000 || targetBp !in 0..100_000) return "El margen debe estar entre 0 y 1000 %"
        if (targetBp in 1 until minBp) return "El margen del precio sugerido no puede ser menor que el mínimo"
        put(KEY_MIN_MARGIN, minBp.toString(), userId)
        put(KEY_TARGET_MARGIN, targetBp.toString(), userId)
        return null
    }

    /** Precio sugerido para [costCents] con el margen deseado, redondeado hacia arriba al peso entero. */
    fun suggestedPrice(costCents: Long): Long {
        val raw = costCents + (costCents * targetMarginBp() + 9_999) / 10_000
        return (raw + 99) / 100 * 100
    }

    // ------------------------------------------------------------ Numeración

    fun prefix(type: DocumentType): String = get(KEY_PREFIX + type.name) ?: Nomenclators.prefixes.getValue(type)

    fun setPrefix(type: DocumentType, prefix: String, userId: String): String? {
        val p = prefix.trim().uppercase()
        if (!Regex("[A-Z0-9]{1,5}").matches(p)) return "El prefijo debe tener de 1 a 5 letras o números"
        if (DocumentType.entries.any { it != type && prefix(it) == p }) return "El prefijo $p ya lo usa otro documento"
        put(KEY_PREFIX + type.name, p, userId)
        return null
    }

    /** Número que llevará el próximo documento de [type]. */
    fun nextNumber(type: DocumentType): Long =
        (db.documentsQueries.currentSequence(type.name).executeAsOneOrNull() ?: 0L) + 1

    /** Para continuar una numeración en papel: solo se puede subir, nunca repetir números. */
    fun setNextNumber(type: DocumentType, next: Long, userId: String): String? {
        if (next < nextNumber(type)) return "Solo se puede aumentar: el próximo ya es ${nextNumber(type)}"
        db.transaction {
            db.documentsQueries.ensureSequence(type.name)
            db.documentsQueries.raiseSequence(next - 1, type.name)
        }
        audit(userId, "NUMBERING_CHANGED", "document_sequence", type.name, "${prefix(type)} → $next")
        return null
    }

    /** «ENT-0001», o «ENT-02-0001» si se indica el número corto del dispositivo que lo hizo. */
    fun format(type: DocumentType, number: Long, deviceNumber: Long? = null): String =
        prefix(type) + (deviceNumber?.let { "-" + it.toString().padStart(2, '0') } ?: "") + "-" + number.toString().padStart(4, '0')

    // ------------------------------------------------------------

    private fun get(key: String): String? = db.settingsQueries.get(key).executeAsOneOrNull()

    private fun put(key: String, value: String, userId: String) {
        val now = clock()
        db.settingsQueries.put(key, value, now)
        audit(userId, "SETTING_CHANGED", "setting", key, value)
    }

    private fun audit(userId: String, action: String, entity: String, entityId: String?, details: String?) =
        db.auditQueries.insert(newId(), clock(), userId, action, entity, entityId, details, deviceCode)

    companion object {
        const val KEY_NEGATIVE = "allow_negative_stock"
        const val KEY_MIN_STOCK = "default_min_stock_milli"
        const val KEY_TRANSFER_CONFIRM = "transfer_requires_confirmation"
        const val KEY_COSTING = "costing_method"
        const val KEY_MIN_MARGIN = "min_margin_bp"
        const val KEY_TARGET_MARGIN = "target_margin_bp"
        const val KEY_PREFIX = "doc_prefix_"

        /** Carga los nomencladores básicos si la base está vacía (al instalar o tras migrar). */
        fun seedDefaults(db: ColmadoDatabase, deviceCode: String, now: Long) {
            if (db.catalogQueries.selectUnits().executeAsList().isEmpty()) {
                Nomenclators.units.take(Nomenclators.DEFAULT_UNITS).forEach {
                    db.catalogQueries.insertUnit(newId(), it.name, it.abbreviation, if (it.decimals) 1 else 0, now, now, deviceCode)
                }
            }
            if (db.catalogQueries.selectCategories().executeAsList().isEmpty()) {
                Nomenclators.categories.take(Nomenclators.DEFAULT_CATEGORIES).forEach {
                    db.catalogQueries.insertCategory(newId(), it, null, now, now, deviceCode)
                }
            }
            if (db.adjustmentReasonsQueries.selectReasons().executeAsList().isEmpty()) {
                Nomenclators.reasons.take(Nomenclators.DEFAULT_REASONS).forEach {
                    db.adjustmentReasonsQueries.insertReason(newId(), it.name, it.direction.name, now, now, deviceCode)
                }
            }
        }
    }
}
