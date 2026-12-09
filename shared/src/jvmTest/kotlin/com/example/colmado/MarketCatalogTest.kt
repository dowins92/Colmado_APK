package com.example.colmado

import com.example.colmado.data.CubanMarket
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.Nomenclators
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductService
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Catálogo del mercado cubano: se carga sin precio ni costo y sin duplicar. */
class MarketCatalogTest {
    private val device = "CLM-TEST-0000-0000-0000"

    @Test
    fun catalogoBienFormado() {
        val names = CubanMarket.items.map { it.name.lowercase() }
        assertEquals(names.size, names.toSet().size, "Hay productos repetidos")
        assertTrue(CubanMarket.items.size >= 100)
        // Unidades y dibujos que existen
        val units = Nomenclators.units.map { it.name }
        assertTrue(CubanMarket.items.all { it.unit in units })
        val shapes = setOf("Bottle", "Can", "Bread", "Bag", "Carton", "Eggs", "Jar", "Bar", "Roll", "Tube")
        assertTrue(CubanMarket.items.all { it.shape in shapes })
        assertTrue(CubanMarket.items.any { it.name.startsWith("Cerveza Cristal") })
        assertTrue(CubanMarket.items.any { it.name.startsWith("Refresco Naranja Ciego Montero") })
    }

    @Test
    fun cuentaComoCargadoSiYaHayProductosDelCatalogo() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        val products = ProductService(db, device)
        val unit = com.example.colmado.data.WarehouseSettings(db, device).units().first().id
        // Cargados antes de la marca de «ya cargado»: 10 productos del catálogo creados a mano
        CubanMarket.items.take(9).forEach { products.create(com.example.colmado.data.ProductInput(it.name, null, unit, null, 0, 0, 0, false, null), admin).getOrThrow() }
        assertTrue(!CubanMarket.alreadyLoaded(db))
        products.create(com.example.colmado.data.ProductInput(CubanMarket.items[9].name, null, unit, null, 0, 0, 0, false, null), admin).getOrThrow()
        assertTrue(CubanMarket.alreadyLoaded(db))
    }

    @Test
    fun seCargaSinPrecioNiCostoYSinDuplicar() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        val products = ProductService(db, device)

        val beers = CubanMarket.items.filter { it.category == "Bebidas alcohólicas" }
        assertEquals(beers.size, CubanMarket.load(db, device, admin, beers).getOrThrow())
        assertTrue(CubanMarket.alreadyLoaded(db))
        assertTrue(CubanMarket.load(db, device, admin, beers).isFailure) // de un solo uso
        assertTrue(products.all().all { it.price_cents == 0L && it.cost_cents == 0L })
        assertTrue(products.all().all { it.category_name == "Bebidas alcohólicas" })
        assertEquals(CubanMarket.items.size - beers.size, CubanMarket.missing(db, device).size)
        // Solo están en Productos: ni en el inventario, ni agotados en las alertas, ni en el Mostrador
        val ops0 = OperationsService(db, device)
        ops0.locations().forEach { assertTrue(db.stockQueries.productsWithStock(it.id).executeAsList().isEmpty()) }
        assertTrue(com.example.colmado.data.AlertsService(db, device).stock().isEmpty())
        val area = ops0.locations().first { it.kind == "SALES_AREA" }
        assertTrue(com.example.colmado.ui.ventas.mostrador.MostradorStore(db, device, area.id, area.name).catalog().isEmpty())

        // La primera entrada le pone el costo
        val cristal = products.all().first { it.name.startsWith("Cerveza Cristal") }
        val ops = OperationsService(db, device)
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        assertIs<OperationResult.Done>(ops.post(DocumentType.PURCHASE, admin, listOf(OperationLine(cristal.id, 24_000, 18_000)), toLocationId = central))
        assertEquals(18_000, products.byId(cristal.id)!!.cost_cents)
        assertEquals(0, products.byId(cristal.id)!!.price_cents)
    }
}
