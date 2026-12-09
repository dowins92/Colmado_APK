package com.example.colmado.data

import com.example.colmado.db.ColmadoDatabase

/**
 * Productos de ejemplo para probar Colmado: se dan de alta con su dibujo, entran al almacén
 * central con una entrada (ENT) y parte se envía al área de venta con una salida (SAL), como se
 * haría de verdad. Solo se cargan si aún no hay productos.
 */
object SampleData {
    private class Sample(
        val name: String, val category: String, val unit: String, val shape: String, val color: String,
        val price: Long, val cost: Long, val received: Int, val toArea: Int, val barcode: String, val favorite: Boolean = false,
    )

    private val samples = listOf(
        Sample("Refresco de cola 1.5 L", "Bebidas", "Unidad", "Bottle", "D32F2F", 35_000, 26_000, 48, 24, "7501000001", true),
        Sample("Agua natural 1 L", "Bebidas", "Unidad", "Bottle", "29B6F6", 15_000, 10_000, 60, 30, "7501000002", true),
        Sample("Jugo de naranja 1 L", "Bebidas", "Unidad", "Carton", "FF9800", 32_000, 24_000, 24, 6, "7501000003"),
        Sample("Cerveza lata", "Bebidas", "Unidad", "Can", "FFB300", 24_000, 18_000, 72, 36, "7501000004", true),
        Sample("Malta lata", "Bebidas", "Unidad", "Can", "6D4C41", 22_000, 16_000, 24, 0, "7501000005"),
        Sample("Pan de agua", "Alimentos", "Unidad", "Bread", "E6A85C", 5_000, 3_500, 80, 60, "7501000006", true),
        Sample("Arroz", "Alimentos", "Libra", "Bag", "43A047", 28_000, 21_000, 100, 40, "7501000007", true),
        Sample("Azúcar", "Alimentos", "Libra", "Bag", "1E88E5", 25_000, 19_000, 60, 20, "7501000008"),
        Sample("Frijoles negros", "Alimentos", "Libra", "Bag", "3E2723", 35_000, 27_000, 50, 4, "7501000009"),
        Sample("Aceite 1 L", "Alimentos", "Unidad", "Bottle", "FBC02D", 95_000, 78_000, 24, 12, "7501000010"),
        Sample("Café molido 250 g", "Alimentos", "Unidad", "Jar", "5D4037", 90_000, 70_000, 20, 9, "7501000011", true),
        Sample("Leche entera 1 L", "Lácteos", "Unidad", "Carton", "1565C0", 40_000, 30_000, 30, 20, "7501000012", true),
        Sample("Huevos (cartón de 30)", "Lácteos", "Unidad", "Eggs", "F6E7CF", 300_000, 250_000, 10, 7, "7501000013"),
        Sample("Queso de freír 500 g", "Lácteos", "Unidad", "Bar", "FFE082", 120_000, 95_000, 8, 2, "7501000014"),
        Sample("Detergente 1 kg", "Limpieza", "Unidad", "Bag", "00897B", 65_000, 50_000, 20, 15, "7501000015"),
        Sample("Cloro 1 L", "Limpieza", "Unidad", "Bottle", "26C6DA", 25_000, 18_000, 30, 22, "7501000016"),
        Sample("Jabón de baño", "Higiene", "Unidad", "Bar", "F48FB1", 15_000, 10_000, 40, 30, "7501000017"),
        Sample("Pasta dental", "Higiene", "Unidad", "Tube", "EF5350", 30_000, 22_000, 20, 10, "7501000018"),
        Sample("Papel higiénico (4 rollos)", "Higiene", "Paquete", "Roll", "ECEFF1", 45_000, 35_000, 25, 12, "7501000019"),
    )

    val count: Int get() = samples.size

    /**
     * Carga los productos de ejemplo; devuelve un resumen o el motivo por el que no se cargaron.
     * Desde la app solo se crean los productos ([withStock] = false): el almacén no recibe nada
     * hasta que se registre una entrada. Las pruebas automáticas los cargan con existencias.
     */
    fun load(db: ColmadoDatabase, deviceCode: String, userId: String, withStock: Boolean = true): Result<String> {
        val products = ProductService(db, deviceCode)
        if (products.all().isNotEmpty()) return Result.failure(IllegalStateException("Ya hay productos: los de ejemplo solo se cargan con el catálogo vacío"))
        val warehouse = WarehouseSettings(db, deviceCode)
        val operations = OperationsService(db, deviceCode)
        val locations = operations.locations()
        val central = locations.firstOrNull { it.kind == "CENTRAL" } ?: return Result.failure(IllegalStateException("Falta el almacén central"))
        val area = locations.firstOrNull { it.kind == "SALES_AREA" } ?: return Result.failure(IllegalStateException("Falta un área de venta"))

        fun categoryId(name: String): String = warehouse.categories().firstOrNull { it.name.equals(name, true) }?.id
            ?: run { warehouse.addCategory(name, userId); warehouse.categories().first { it.name.equals(name, true) }.id }

        fun unitId(name: String): String = warehouse.units().firstOrNull { it.name.equals(name, true) }?.id
            ?: run {
                val def = Nomenclators.units.first { it.name == name }
                warehouse.addUnit(def.name, def.abbreviation, def.decimals, userId)
                warehouse.units().first { it.name.equals(name, true) }.id
            }

        val ids = samples.associateWith { s ->
            products.create(
                ProductInput(
                    name = s.name, categoryId = categoryId(s.category), unitId = unitId(s.unit), barcode = s.barcode,
                    costCents = s.cost, priceCents = s.price, minStockMilli = Qty.units(5), favorite = s.favorite,
                    art = ProductArtKey.encode(s.shape, s.color),
                ),
                userId,
            ).getOrThrow()
        }
        if (!withStock) return Result.success("${samples.size} productos de ejemplo creados en Productos (sin existencias: regístralas con una entrada al almacén)")
        val entry = operations.post(
            DocumentType.RECEIPT, userId,
            samples.map { OperationLine(ids.getValue(it), Qty.units(it.received), it.cost) },
            toLocationId = central.id, notes = "Inventario inicial (productos de ejemplo)",
        )
        if (entry is OperationResult.Failed) return Result.failure(IllegalStateException(entry.message))
        val issue = operations.post(
            DocumentType.ISSUE, userId,
            samples.filter { it.toArea > 0 }.map { OperationLine(ids.getValue(it), Qty.units(it.toArea)) },
            fromLocationId = central.id, toLocationId = area.id, notes = "Surtido inicial del área de venta",
        )
        if (issue is OperationResult.Failed) return Result.failure(IllegalStateException(issue.message))
        return Result.success(
            "${samples.size} productos cargados: entrada ${(entry as OperationResult.Done).number} al ${central.name} " +
                "y salida ${(issue as OperationResult.Done).number} a ${area.name}"
        )
    }
}
