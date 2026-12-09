package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/** Una materia prima de la ficha: cuánto lleva un lote y lo que cuesta al costo actual. */
data class RecipeItem(val productId: String, val name: String, val unit: String, val qtyMilli: Long, val unitCostCents: Long) {
    val costCents: Long get() = qtyMilli * unitCostCents / Qty.ONE
}

/**
 * Ficha de costo de un producto elaborado. Los gastos son por lote; [yieldMilli] es lo que sale de
 * un lote. El costo unitario se reparte entre lo que rinde el lote y el margen da el precio sugerido.
 */
data class RecipeSheet(
    val id: String?,
    val productId: String,
    val productName: String,
    val unit: String,
    val priceCents: Long,
    val yieldMilli: Long,
    val laborCents: Long,
    val energyCents: Long,
    val otherCents: Long,
    val marginBp: Long,
    val notes: String?,
    val items: List<RecipeItem>,
) {
    val materialsCents: Long get() = items.sumOf { it.costCents }
    val expensesCents: Long get() = laborCents + energyCents + otherCents
    val batchCostCents: Long get() = materialsCents + expensesCents
    /** Costo de una unidad del producto elaborado. */
    val unitCostCents: Long get() = if (yieldMilli <= 0) 0 else (batchCostCents * Qty.ONE + yieldMilli / 2) / yieldMilli
    /** Precio de venta sugerido: costo unitario + margen. */
    val suggestedPriceCents: Long get() = unitCostCents + (unitCostCents * marginBp + 5_000) / 10_000
    /** Margen real con el precio de venta actual (centésimas de %), o null si no hay costo. */
    val currentMarginBp: Long? get() = if (unitCostCents <= 0) null else (priceCents - unitCostCents) * 10_000 / unitCostCents
}

/** Lo que pide producir [qtyMilli] según la ficha, y lo que hay en el área de elaboración. */
data class ProductionNeed(val productId: String, val name: String, val unit: String, val plannedMilli: Long, val availableMilli: Long, val unitCostCents: Long) {
    val enough: Boolean get() = availableMilli >= plannedMilli
}

/** Una producción registrada (para la lista). */
data class ProductionRecord(
    val documentId: String,
    val number: String,
    val at: Long,
    val location: String,
    val user: String,
    val productName: String,
    val unit: String,
    val qtyMilli: Long,
    val unitCostCents: Long,
    val cancelled: Boolean,
    val locationId: String? = null,
)

/** Existencia de un producto en un área de elaboración. */
data class AreaStock(val productId: String, val name: String, val unit: String, val decimals: Boolean, val qtyMilli: Long, val elaborated: Boolean)

/** Resumen de producción de un período. */
data class ProductionReport(
    /** Producto elaborado → cantidad y costo total. */
    val produced: List<ProducedTotal>,
    /** Materia prima → consumo según ficha y consumo real. */
    val consumption: List<ConsumptionTotal>,
) {
    val producedCostCents: Long get() = produced.sumOf { it.costCents }
    val differenceCostCents: Long get() = consumption.sumOf { it.differenceCostCents }
}

data class ProducedTotal(val productId: String, val name: String, val unit: String, val qtyMilli: Long, val costCents: Long, val batches: Int) {
    val unitCostCents: Long get() = if (qtyMilli == 0L) 0 else costCents * Qty.ONE / qtyMilli
}

data class ConsumptionTotal(val productId: String, val name: String, val unit: String, val plannedMilli: Long, val actualMilli: Long, val actualCostCents: Long) {
    val differenceMilli: Long get() = actualMilli - plannedMilli
    /** Lo que costó de más (positivo) o de menos lo consumido frente a la ficha. */
    val differenceCostCents: Long get() = if (actualMilli == 0L) 0 else actualCostCents * differenceMilli / actualMilli
}

/**
 * Área de Elaboración: fichas de costo, producción y sus reportes.
 *
 * Producir es un documento PRODUCTION en el área de elaboración: resta las materias primas
 * consumidas (lo que de verdad se usó, que puede diferir de la ficha) y suma el producto elaborado
 * con su costo real = materias primas consumidas + gastos de la ficha repartidos. El costo del
 * producto se actualiza igual que en una entrada (promedio o último costo).
 */
class ProductionService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)
    private val inventory = InventoryService(db, deviceCode, clock, allowNegativeStock = { WarehouseSettings(db, deviceCode).allowNegativeStock() })

    /** Áreas de elaboración (ubicaciones de tipo PRODUCTION). */
    fun productionAreas() = operations.locations().filter { it.kind == "PRODUCTION" }

    // ------------------------------------------------------------------ Fichas de costo

    fun sheets(): List<RecipeSheet> = db.recipesQueries.activeRecipes().executeAsList().map { r ->
        RecipeSheet(r.id, r.product_id, r.product_name, r.unit_abbr, r.price_cents, r.yield_milli, r.labor_cents, r.energy_cents, r.other_cents, r.margin_bp, r.notes, items(r.id))
    }

    fun sheet(id: String): RecipeSheet? = sheets().firstOrNull { it.id == id }

    private fun items(recipeId: String) = db.recipesQueries.recipeLines(recipeId).executeAsList().map {
        RecipeItem(it.product_id, it.product_name, it.unit_abbr, it.qty_milli, it.cost_cents)
    }

    /** Ficha nueva (en blanco) para un producto, para el editor. */
    fun blank(productId: String): RecipeSheet? {
        val p = ProductService(db, deviceCode).all().firstOrNull { it.id == productId } ?: return null
        return RecipeSheet(null, p.id, p.name, p.unit_abbr, p.price_cents, Qty.ONE, 0, 0, 0, 3_000, null, emptyList())
    }

    /** Recalcula una ficha (al editarla) con el costo actual de cada materia prima. */
    fun withItems(sheet: RecipeSheet, lines: List<Pair<String, Long>>): RecipeSheet {
        val products = ProductService(db, deviceCode).all().associateBy { it.id }
        return sheet.copy(items = lines.mapNotNull { (id, qty) ->
            products[id]?.let { RecipeItem(id, it.name, it.unit_abbr, qty, it.cost_cents) }
        })
    }

    /** Guarda la ficha (nueva o cambiada); las materias primas se reemplazan. Devuelve el id. */
    fun save(sheet: RecipeSheet, userId: String): Result<String> {
        if (sheet.yieldMilli <= 0) return Result.failure(IllegalArgumentException("Indica cuánto rinde un lote"))
        if (sheet.items.isEmpty()) return Result.failure(IllegalArgumentException("Añade al menos una materia prima"))
        if (sheet.items.any { it.productId == sheet.productId }) return Result.failure(IllegalArgumentException("Un producto no puede ser materia prima de sí mismo"))
        if (sheet.items.any { it.qtyMilli <= 0 }) return Result.failure(IllegalArgumentException("Todas las cantidades deben ser mayores que cero"))
        if (sheet.items.map { it.productId }.toSet().size != sheet.items.size) return Result.failure(IllegalArgumentException("Hay una materia prima repetida"))
        val now = clock()
        val id = sheet.id ?: db.recipesQueries.recipeOfProduct(sheet.productId).executeAsOneOrNull()?.id
        return runCatching {
            db.transactionWithResult {
                val recipeId = if (id == null) {
                    newId().also { db.recipesQueries.insertRecipe(it, sheet.productId, sheet.yieldMilli, sheet.laborCents, sheet.energyCents, sheet.otherCents, sheet.marginBp, sheet.notes?.trim()?.ifBlank { null }, now, now, deviceCode) }
                } else {
                    db.recipesQueries.updateRecipe(sheet.yieldMilli, sheet.laborCents, sheet.energyCents, sheet.otherCents, sheet.marginBp, sheet.notes?.trim()?.ifBlank { null }, now, id)
                    db.recipesQueries.deleteRecipeLines(now, id)
                    id
                }
                sheet.items.forEach { db.recipesQueries.insertRecipeLine(newId(), recipeId, it.productId, it.qtyMilli, now, now, deviceCode) }
                db.auditQueries.insert(newId(), now, userId, if (id == null) "RECIPE_CREATED" else "RECIPE_UPDATED", "recipe", recipeId, sheet.productName, deviceCode)
                recipeId
            }
        }
    }

    fun remove(id: String, userId: String) {
        val now = clock()
        db.transaction {
            db.recipesQueries.deactivateRecipe(now, id)
            db.auditQueries.insert(newId(), now, userId, "RECIPE_REMOVED", "recipe", id, null, deviceCode)
        }
    }

    /** Pone como precio de venta del producto el precio sugerido por la ficha. */
    fun applySuggestedPrice(sheet: RecipeSheet, userId: String) {
        val p = db.catalogQueries.selectProductById(sheet.productId).executeAsOne()
        val now = clock()
        db.transaction {
            db.catalogQueries.updatePrice(sheet.suggestedPriceCents, p.cost_cents, now, p.id)
            db.auditQueries.insert(newId(), now, userId, "PRICE_FROM_RECIPE", "product", p.id, "${p.price_cents} → ${sheet.suggestedPriceCents}", deviceCode)
        }
    }

    // ------------------------------------------------------------------ Producir

    /** Lo que pide la ficha para producir [qtyMilli] y lo que hay en el área [locationId]. */
    fun needs(sheet: RecipeSheet, qtyMilli: Long, locationId: String): List<ProductionNeed> = sheet.items.map { i ->
        ProductionNeed(i.productId, i.name, i.unit, planned(i.qtyMilli, qtyMilli, sheet.yieldMilli), operations.stockOf(i.productId, locationId), i.unitCostCents)
    }

    private fun planned(lineMilli: Long, qtyMilli: Long, yieldMilli: Long) = (lineMilli * qtyMilli + yieldMilli / 2) / yieldMilli

    /**
     * Registra la producción de [qtyMilli] de la ficha en [locationId]. [consumed]: lo que se usó
     * de verdad de cada materia prima (si falta, lo de la ficha).
     */
    fun produce(sheet: RecipeSheet, locationId: String, qtyMilli: Long, consumed: Map<String, Long>, userId: String, notes: String? = null): OperationResult {
        if (sheet.id == null) return OperationResult.Failed("Guarda primero la ficha de costo")
        if (qtyMilli <= 0) return OperationResult.Failed("Indica cuánto se produjo")
        val loc = operations.locations().firstOrNull { it.id == locationId } ?: return OperationResult.Failed("Elige el área de elaboración")
        if (loc.kind != "PRODUCTION") return OperationResult.Failed("La producción se registra en un área de elaboración")
        val needs = needs(sheet, qtyMilli, locationId)
        val used = needs.associate { it.productId to (consumed[it.productId] ?: it.plannedMilli) }
        if (used.values.any { it < 0 }) return OperationResult.Failed("Las cantidades consumidas no pueden ser negativas")

        // Costo real: lo consumido al costo actual + los gastos de la ficha repartidos por lo producido
        val materials = needs.sumOf { n -> (used[n.productId] ?: 0) * n.unitCostCents / Qty.ONE }
        val expenses = (sheet.expensesCents * qtyMilli + sheet.yieldMilli / 2) / sheet.yieldMilli
        val unitCost = ((materials + expenses) * Qty.ONE + qtyMilli / 2) / qtyMilli
        // El costo del producto elaborado se calcula con las existencias de antes (como una entrada)
        val costBefore = db.catalogQueries.selectProductById(sheet.productId).executeAsOne().cost_cents
        val stockBefore = maxOf(0L, db.stockQueries.totalOf(sheet.productId).executeAsOne() ?: 0L)
        val newCost = operations.newCost(OperationLine(sheet.productId, qtyMilli, unitCost))

        val lines = needs.filter { (used[it.productId] ?: 0) > 0 }.map { n -> LineInput(n.productId, -(used[n.productId] ?: 0), unitCostCents = n.unitCostCents) } +
            LineInput(sheet.productId, qtyMilli, unitPriceCents = unitCost, unitCostCents = unitCost)
        val input = DocumentInput(
            type = DocumentType.PRODUCTION, userId = userId, lines = lines, toLocationId = locationId,
            notes = notes?.trim()?.ifBlank { null } ?: "Ficha: ${sheet.productName}",
        )
        return when (val r = inventory.post(input)) {
            is PostResult.Posted -> {
                val now = clock()
                db.transaction {
                    // Junto a lo consumido se guarda lo que pedía la ficha (para comparar en los reportes)
                    val planned = needs.associate { it.productId to it.plannedMilli }
                    db.documentsQueries.linesOf(r.documentId).executeAsList().forEach { l ->
                        val p = if (l.qty_milli < 0) planned[l.product_id] else qtyMilli
                        db.documentsQueries.setLinePlanned(p, l.id)
                    }
                    db.catalogQueries.updateCost(newCost, now, sheet.productId)
                    db.costsQueries.insertCostChange(
                        newId(), sheet.productId, r.documentId, qtyMilli, unitCost, costBefore, newCost, stockBefore,
                        WarehouseSettings(db, deviceCode).costingMethod().name, userId, now, deviceCode,
                    )
                }
                val doc = operations.document(r.documentId)!!
                OperationResult.Done(r.documentId, operations.number(doc), pending = false)
            }
            is PostResult.InsufficientStock -> {
                val name = db.catalogQueries.selectProductById(r.productId).executeAsOneOrNull()?.name ?: "una materia prima"
                OperationResult.Failed("No hay suficiente «$name» en ${loc.name}: hay ${Quantities.format(r.availableMilli)} y se necesitan ${Quantities.format(r.requestedMilli)}. Envíala primero desde el almacén.")
            }
            is PostResult.Invalid -> OperationResult.Failed(r.reason)
        }
    }

    /**
     * Envía lo elaborado (u otra mercancía del área) de un área de elaboración a un área de venta:
     * una salida «a venta o elaboración» que el área de venta ve en Mercancía recibida.
     * [lines]: producto → cantidad.
     */
    fun sendToSale(fromLocationId: String, toLocationId: String, lines: List<Pair<String, Long>>, userId: String, notes: String? = null): OperationResult {
        val locations = operations.locations()
        val from = locations.firstOrNull { it.id == fromLocationId } ?: return OperationResult.Failed("Elige el área de elaboración")
        if (from.kind != "PRODUCTION") return OperationResult.Failed("Se envía desde un área de elaboración")
        val to = locations.firstOrNull { it.id == toLocationId } ?: return OperationResult.Failed("Elige el área de venta")
        if (to.kind != "SALES_AREA") return OperationResult.Failed("Se envía a un área de venta")
        val sent = lines.filter { it.second > 0 }
        if (sent.isEmpty()) return OperationResult.Failed("Indica qué se envía")
        return operations.post(
            DocumentType.ISSUE, userId, sent.map { OperationLine(it.first, it.second) },
            fromLocationId = fromLocationId, toLocationId = toLocationId, notes = notes,
        )
    }

    /** Lo que hay en un área (producto, nombre, unidad, si admite decimales, cantidad), lo elaborado primero. */
    fun stockAt(locationId: String): List<AreaStock> {
        val elaborated = sheets().map { it.productId }.toSet()
        val units = db.catalogQueries.selectUnits().executeAsList().associateBy { it.id }
        return db.stockQueries.productsWithStock(locationId).executeAsList()
            .filter { it.qty_milli > 0 }
            .map { p -> val u = units[p.unit_id]; AreaStock(p.id, p.name, u?.abbreviation ?: "", u?.allows_decimals == 1L, p.qty_milli, p.id in elaborated) }
            .sortedWith(compareBy<AreaStock> { !it.elaborated }.thenBy { it.name.lowercase() })
    }

    /** Producciones de un período (la más reciente primero). */
    fun productions(from: Long, to: Long): List<ProductionRecord> =
        db.recipesQueries.productionLines(from, to).executeAsList().groupBy { it.document_id }.mapNotNull { (docId, lines) ->
            val out = lines.firstOrNull { it.qty_milli > 0 } ?: return@mapNotNull null
            val doc = operations.document(docId) ?: return@mapNotNull null
            ProductionRecord(
                docId, operations.number(doc), out.created_at, operations.locationName(out.location_to_id), operations.userName(out.user_id),
                out.product_name, out.unit_abbr, out.qty_milli, out.unit_cost_cents, doc.status == "CANCELLED", out.location_to_id,
            )
        }

    /** Lo producido y lo consumido (según ficha y real) en un período. */
    fun report(from: Long, to: Long): ProductionReport {
        val lines = db.recipesQueries.productionLines(from, to).executeAsList()
        val produced = lines.filter { it.qty_milli > 0 }.groupBy { it.product_id }.map { (id, l) ->
            ProducedTotal(id, l.first().product_name, l.first().unit_abbr, l.sumOf { it.qty_milli }, l.sumOf { it.qty_milli * it.unit_cost_cents / Qty.ONE }, l.map { it.document_id }.toSet().size)
        }.sortedByDescending { it.costCents }
        val consumption = lines.filter { it.qty_milli < 0 }.groupBy { it.product_id }.map { (id, l) ->
            ConsumptionTotal(
                id, l.first().product_name, l.first().unit_abbr,
                plannedMilli = l.sumOf { it.planned_qty_milli ?: -it.qty_milli },
                actualMilli = l.sumOf { -it.qty_milli },
                actualCostCents = l.sumOf { -it.qty_milli * it.unit_cost_cents / Qty.ONE },
            )
        }.sortedByDescending { kotlin.math.abs(it.differenceCostCents) }
        return ProductionReport(produced, consumption)
    }
}
