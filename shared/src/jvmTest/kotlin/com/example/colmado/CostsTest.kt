package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.AlertsService
import com.example.colmado.data.CostingMethod
import com.example.colmado.data.CurrencyService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.Rates
import com.example.colmado.data.UserService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Costos con precios variables (v13): promedio ponderado con historial, margen mínimo y compras en divisas. */
class CostsTest {
    private val device = "CLM-TEST-0000-0000-0000"

    private class Shop(device: String) {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()).also { DatabaseSeeder.ensureDefaults(it, device) }
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        val ops = OperationsService(db, device)
        val warehouse = WarehouseSettings(db, device)
        val products = ProductService(db, device)
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val arroz = products.create(ProductInput("Arroz", null, warehouse.units().first().id, null, 0, 26_000, 0, false, null), admin).getOrThrow()
        fun buy(qty: Long, cost: Long, supplier: String? = null) =
            ops.post(DocumentType.PURCHASE, admin, listOf(OperationLine(arroz, qty, cost)), toLocationId = central, partyId = supplier)
        fun cost() = products.byId(arroz)!!.cost_cents
    }

    @Test
    fun promedioPonderadoConSuHistorial() {
        val s = Shop(device)
        assertEquals(CostingMethod.AVERAGE, s.warehouse.costingMethod())
        val supplier = s.ops.addSupplier("Mipyme La Habana", null, s.admin).getOrThrow()
        assertIs<OperationResult.Done>(s.buy(10_000, 20_000, supplier)) // 10 lb a $200
        assertEquals(20_000, s.cost())
        assertIs<OperationResult.Done>(s.buy(10_000, 30_000)) // otras 10 lb a $300
        assertEquals(25_000, s.cost()) // (10×200 + 10×300) ÷ 20 = 250

        val history = AlertsService(s.db, device).costHistory(s.arroz)
        assertEquals(2, history.size)
        val last = history.first()
        assertEquals(20_000, last.costBeforeCents)
        assertEquals(25_000, last.costAfterCents)
        assertEquals(30_000, last.purchaseCostCents)
        assertEquals(10_000, last.qtyMilli)
        assertEquals(CostingMethod.AVERAGE, last.method)
        assertTrue(last.document!!.isNotBlank())
        assertEquals("Mipyme La Habana", history.last().supplier)
        assertEquals(0, history.last().costBeforeCents)
    }

    @Test
    fun margenMinimoAvisaYSugierePrecio() {
        val s = Shop(device)
        val alerts = AlertsService(s.db, device)
        s.buy(10_000, 20_000) // costo $200, precio $260: margen 30 %
        assertTrue(alerts.lowMargins().isEmpty()) // sin margen mínimo no hay avisos
        assertEquals("El margen del precio sugerido no puede ser menor que el mínimo", s.warehouse.setMargins(3_000, 2_000, s.admin))
        assertNull(s.warehouse.setMargins(2_500, 3_500, s.admin))
        assertTrue(alerts.lowMargins().isEmpty())

        s.buy(10_000, 30_000) // el costo sube a $250: con $260 el margen es 4 %
        val low = alerts.lowMargins().single()
        assertEquals(400, low.marginBp)
        assertEquals(33_800, low.suggestedCents) // 250 × 1,35 = 337,50 → se redondea a $338
        assertNull(alerts.applyPrice(s.arroz, low.suggestedCents, s.admin))
        assertEquals(33_800, s.products.byId(s.arroz)!!.price_cents)
        assertTrue(alerts.lowMargins().isEmpty())
    }

    @Test
    fun compraEnDivisasGuardaMonedaTasaYCosto() {
        val s = Shop(device)
        val currencies = CurrencyService(s.db, device)
        assertNull(currencies.add("USD", "Dólar", "US$", s.admin))
        assertNull(currencies.setRate("USD", Rates.parse("320")!!, s.admin))
        // 10 lb a 0,75 USD pagadas a 330 (no a la tasa vigente)
        val rate = Rates.parse("330")!!
        val r = s.ops.post(
            DocumentType.PURCHASE, s.admin, listOf(OperationLine(s.arroz, 10_000, Rates.toBase(75, rate), foreignCostCents = 75)),
            toLocationId = s.central, currencyCode = "USD", rateMicro = rate,
        )
        assertIs<OperationResult.Done>(r)
        val doc = s.ops.document(r.documentId)!!
        assertEquals("USD", doc.currency_code)
        assertEquals(rate, doc.exchange_rate_micro)
        val line = s.ops.lines(r.documentId).single()
        assertEquals(75, line.foreign_cost_cents)
        assertEquals(24_750, line.unit_cost_cents) // 0,75 × 330 = $247,50
        assertEquals(24_750, s.cost())
        val h = AlertsService(s.db, device).costHistory(s.arroz).single()
        assertEquals("USD", h.currencyCode)
        assertEquals(75, h.foreignCostCents)
    }

    @Test
    fun migracionDeV12aV13() {
        val v12 = File("src/commonMain/sqldelight/databases/12.db")
        val copy = File.createTempFile("colmado-v12", ".db").also { v12.copyTo(it, overwrite = true); it.deleteOnExit() }
        val d = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('u','Ana','ADMIN','h','s',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO location VALUES ('c','Central','CENTRAL',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO document(id, type, number, status, location_to_id, user_id, created_at, updated_at, origin_device) VALUES ('d','PURCHASE',1,'CONFIRMED','c','u',1,1,'dev')", 0)
        ColmadoDatabase.Schema.migrate(d, 12, ColmadoDatabase.Schema.version).value
        val db = createDatabase(d)
        val doc = db.documentsQueries.selectDocument("d").executeAsOne()
        assertEquals("PURCHASE", doc.type)
        assertNull(doc.currency_code)
        assertTrue(db.costsQueries.costHistory("x", 10).executeAsList().isEmpty())
    }
}
