package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/** Un producto «caja» que se desagrega en otro «suelto»: [unitsMilli] sueltos por caja. */
data class UnbundleInfo(
    val boxId: String,
    val boxName: String,
    val boxUnit: String,
    val looseId: String,
    val looseName: String,
    val looseUnit: String,
    val unitsMilli: Long,
)

/**
 * Desagregación (v14). Cada producto entra y sale en su propia unidad de medida: una caja de
 * cigarros se compra en cajas y, cuando se quiere vender suelta, se registra un documento de
 * desagregación (DES-…) que da baja a las cajas y alta a los sueltos, al costo de la caja ÷ las
 * unidades que trae. El suelto es otro producto, con su propio precio (puede ser mayor que su parte
 * de la caja).
 */
class UnbundleService(
    private val db: ColmadoDatabase,
    private val deviceCode: String,
    private val clock: () -> Long = ::nowMillis,
) {
    private val operations = OperationsService(db, deviceCode, clock)
    private val inventory = InventoryService(db, deviceCode, clock, allowNegativeStock = { WarehouseSettings(db, deviceCode).allowNegativeStock() })

    /** La desagregación de una caja, o null si no se desagrega. */
    fun infoOf(boxId: String): UnbundleInfo? {
        val all = ProductService(db, deviceCode).all()
        val box = all.firstOrNull { it.id == boxId } ?: return null
        val looseId = box.unbundle_into_id ?: return null
        val units = box.unbundle_qty_milli ?: return null
        val loose = all.firstOrNull { it.id == looseId } ?: return null
        return UnbundleInfo(box.id, box.name, box.unit_abbr, loose.id, loose.name, loose.unit_abbr, units)
    }

    /** La caja de la que sale un producto suelto, o null. */
    fun boxOf(looseId: String): UnbundleInfo? =
        ProductService(db, deviceCode).all().firstOrNull { it.unbundle_into_id == looseId && it.active == 1L }?.let { infoOf(it.id) }

    /** Todas las cajas desagregables (para elegir al desagregar en un área). */
    fun boxes(): List<UnbundleInfo> = ProductService(db, deviceCode).all().filter { it.unbundle_into_id != null && it.active == 1L }.mapNotNull { infoOf(it.id) }

    /**
     * Activa la desagregación de [boxId]: [unitsMilli] sueltos por caja. La primera vez crea el
     * producto suelto («… (suelto)», en unidades, misma categoría, sin precio). Devuelve el suelto.
     */
    fun enable(boxId: String, unitsMilli: Long, userId: String): Result<String> = runCatching {
        if (unitsMilli < 2 * Qty.ONE) error("Indica cuántas unidades trae (al menos 2)")
        val products = ProductService(db, deviceCode)
        val box = products.all().firstOrNull { it.id == boxId } ?: error("El producto no existe")
        val now = clock()
        val looseId = box.unbundle_into_id?.takeIf { id -> products.all().any { it.id == id } } ?: run {
            val warehouse = WarehouseSettings(db, deviceCode)
            val unit = warehouse.units().firstOrNull { it.name.equals("Unidad", true) }?.id
                ?: run { warehouse.addUnit("Unidad", "und.", false, userId); warehouse.units().first { it.name.equals("Unidad", true) }.id }
            val base = box.name.replace(Regex("\\s*\\((caja|cartón|paquete)[^)]*\\)", RegexOption.IGNORE_CASE), "").trim()
            var name = "$base (suelto)"
            if (products.all().any { it.name.equals(name, true) }) name = "$base (suelto, ${Quantities.format(unitsMilli)} por ${box.unit_abbr})"
            products.create(
                ProductInput(
                    name = name, categoryId = box.category_id, unitId = unit, barcode = null,
                    costCents = box.cost_cents * Qty.ONE / unitsMilli, priceCents = 0, minStockMilli = 0, favorite = false, art = box.image_path,
                ),
                userId,
            ).getOrThrow()
        }
        db.transaction {
            db.catalogQueries.setUnbundle(looseId, unitsMilli, now, boxId)
            db.auditQueries.insert(newId(), now, userId, "UNBUNDLE_ENABLED", "product", boxId, Quantities.format(unitsMilli), deviceCode)
        }
        looseId
    }

    /** Deja de desagregarse (el suelto y su historial se conservan). */
    fun disable(boxId: String, userId: String) {
        val now = clock()
        db.transaction {
            db.catalogQueries.setUnbundle(null, null, now, boxId)
            db.auditQueries.insert(newId(), now, userId, "UNBUNDLE_DISABLED", "product", boxId, null, deviceCode)
        }
    }

    /**
     * Desagrega [boxesMilli] cajas en [locationId]: documento DES-… con baja de las cajas y alta de
     * los sueltos al costo de la caja repartido. El costo del suelto se pondera como en una entrada.
     */
    fun unbundle(locationId: String, boxId: String, boxesMilli: Long, userId: String, notes: String? = null): OperationResult {
        val info = infoOf(boxId) ?: return OperationResult.Failed("Ese producto no se desagrega")
        if (boxesMilli <= 0 || boxesMilli % Qty.ONE != 0L) return OperationResult.Failed("Indica cuántas cajas enteras se desagregan")
        val loc = operations.locations().firstOrNull { it.id == locationId } ?: return OperationResult.Failed("Elige dónde se desagrega")
        val box = db.catalogQueries.selectProductById(boxId).executeAsOne()
        val looseQty = boxesMilli * info.unitsMilli / Qty.ONE
        val looseCost = box.cost_cents * Qty.ONE / info.unitsMilli
        val loose = db.catalogQueries.selectProductById(info.looseId).executeAsOne()
        val costBefore = loose.cost_cents
        val stockBefore = maxOf(0L, db.stockQueries.totalOf(info.looseId).executeAsOne() ?: 0L)
        val newCost = operations.newCost(OperationLine(info.looseId, looseQty, looseCost))
        val input = DocumentInput(
            type = DocumentType.UNBUNDLE, userId = userId, toLocationId = locationId,
            lines = listOf(
                LineInput(boxId, -boxesMilli, unitCostCents = box.cost_cents),
                LineInput(info.looseId, looseQty, unitPriceCents = looseCost, unitCostCents = looseCost),
            ),
            notes = notes?.trim()?.ifBlank { null } ?: "${Quantities.format(boxesMilli)} ${info.boxUnit} → ${Quantities.format(looseQty)} ${info.looseUnit}",
        )
        return when (val r = db.transactionWithResult {
            inventory.post(input).also { r ->
                if (r is PostResult.Posted) {
                    val now = clock()
                    db.catalogQueries.updateCost(newCost, now, info.looseId)
                    db.costsQueries.insertCostChange(
                        newId(), info.looseId, r.documentId, looseQty, looseCost, costBefore, newCost, stockBefore,
                        WarehouseSettings(db, deviceCode).costingMethod().name, userId, now, deviceCode,
                    )
                }
            }
        }) {
            is PostResult.Posted -> OperationResult.Done(r.documentId, operations.number(operations.document(r.documentId)!!), pending = false)
            is PostResult.InsufficientStock -> OperationResult.Failed(
                "No hay suficientes «${info.boxName}» en ${loc.name}: hay ${Quantities.format(r.availableMilli)} y se necesitan ${Quantities.format(r.requestedMilli)}"
            )
            is PostResult.Invalid -> OperationResult.Failed(r.reason)
        }
    }

    /**
     * Salida del almacén a un área con algunos productos desagregados: la salida (SAL-…) lleva las
     * cajas al área y, en la misma operación, la desagregación (DES-…) las convierte allí en sueltos.
     * [unbundled]: cajas que se envían desagregadas.
     */
    fun issue(
        fromId: String, toId: String, lines: List<OperationLine>, unbundled: Set<String>, userId: String, notes: String? = null,
    ): OperationResult {
        class Abort(text: String) : RuntimeException(text)
        return try {
            db.transactionWithResult {
                val sal = operations.post(DocumentType.ISSUE, userId, lines, fromLocationId = fromId, toLocationId = toId, notes = notes)
                if (sal !is OperationResult.Done) throw Abort((sal as OperationResult.Failed).message)
                val des = lines.filter { it.productId in unbundled }.map { l ->
                    when (val d = unbundle(toId, l.productId, l.qtyMilli, userId, "Desagregado al recibir ${sal.number}")) {
                        is OperationResult.Done -> d.number
                        is OperationResult.Failed -> throw Abort(d.message)
                    }
                }
                OperationResult.Done(sal.documentId, (listOf(sal.number) + des).joinToString(" y "), pending = false)
            }
        } catch (e: Abort) {
            OperationResult.Failed(e.message ?: "No se pudo registrar")
        }
    }
}
