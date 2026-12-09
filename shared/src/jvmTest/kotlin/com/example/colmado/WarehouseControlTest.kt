package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.AlertsService
import com.example.colmado.data.Changeset
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.KardexService
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.OrderLineInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.PurchaseOrderService
import com.example.colmado.data.Qty
import com.example.colmado.data.ReportsService
import com.example.colmado.data.SampleData
import com.example.colmado.data.StockCountService
import com.example.colmado.data.SupplierService
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import java.io.File
import java.util.Properties
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WarehouseControlTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var ops: OperationsService
    private lateinit var admin: String
    private lateinit var central: String
    private lateinit var area: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        ops = OperationsService(db, device)
        central = ops.locations().first { it.kind == "CENTRAL" }.id
        area = ops.locations().first { it.kind == "SALES_AREA" }.id
    }

    private fun product(name: String) = ProductService(db, device).all().first { it.name == name }.id

    @Test
    fun ordenDeCompraConRecepcionParcialYTotal() {
        val suppliers = SupplierService(db, device)
        val prov = suppliers.add("Distribuidora La Habana", "5555 1234", null, admin).getOrThrow()
        val orders = PurchaseOrderService(db, device)
        val arroz = product("Arroz")
        val id = orders.create(prov, central, null, null, listOf(OrderLineInput(arroz, Qty.units(50), 20_000)), admin).getOrThrow()
        assertEquals("OC-0001", orders.number(orders.byId(id)!!))
        val line = orders.lines(id).single()
        val before = ops.stockOf(arroz, central)

        assertIs<OperationResult.Done>(orders.receive(id, mapOf(line.id to Qty.units(30)), admin))
        assertEquals("PARTIAL", orders.byId(id)!!.status)
        assertEquals(before + Qty.units(30), ops.stockOf(arroz, central))
        assertIs<OperationResult.Failed>(orders.receive(id, mapOf(line.id to Qty.units(25)), admin)) // solo faltan 20
        assertIs<OperationResult.Done>(orders.receive(id, mapOf(line.id to Qty.units(20)), admin))
        assertEquals("RECEIVED", orders.byId(id)!!.status)
        assertEquals(2, orders.receptions(id).size)
        assertTrue(orders.pending().isEmpty())
        // El proveedor tiene sus compras y el producto que suministra
        assertEquals(2, suppliers.purchases(prov).size)
        assertEquals(Qty.units(50), suppliers.productsSupplied(prov).single().second)
    }

    @Test
    fun conteoFisicoAjustaLasDiferencias() {
        val counts = StockCountService(db, device)
        val id = counts.open(area, null, admin)
        assertEquals(id, counts.open(area, null, admin)) // uno abierto por ubicación
        val lines = counts.lines(id)
        val cerveza = lines.first { it.product_name == "Cerveza lata" } // 36 en el área
        val agua = lines.first { it.product_name == "Agua natural 1 L" } // 30
        counts.setCounted(cerveza.id, Qty.units(33)) // faltan 3
        counts.setCounted(agua.id, Qty.units(30)) // bien
        val s = counts.summary(id)
        assertEquals(2, s.counted)
        assertEquals(1, s.differences)
        assertEquals(3 * 18_000L, s.shortageCents) // 3 × costo 180
        val number = counts.close(id, admin).getOrThrow()
        assertEquals("CFI-0001", number)
        assertEquals(Qty.units(33), ops.stockOf(cerveza.product_id, area))
        assertEquals(Qty.units(30), ops.stockOf(agua.product_id, area))
        assertEquals("CLOSED", counts.byId(id)!!.status)
        // Kardex de la cerveza en el área: salida inicial y el ajuste
        val k = KardexService(db, device).entries(cerveza.product_id, area)
        assertEquals(DocumentType.PHYSICAL_COUNT, k.first().type)
        assertEquals(-Qty.units(3), k.first().deltaMilli)
        assertEquals(Qty.units(33), k.first().balanceMilli)
        // Y se ve como pérdida en los reportes
        val r = ReportsService(db, device).period(0, Long.MAX_VALUE)
        assertEquals(54_000, r.countLossCents)
    }

    @Test
    fun reportesYAlertas() {
        com.example.colmado.data.CashService(db, device).open(area, 0, admin)
        val vm = MostradorViewModel(MostradorStore(db, device, area, "Área"), admin)
        repeat(3) { vm.add(vm.products.first { it.name == "Cerveza lata" }) }
        vm.receivedText = "1000"
        vm.charge()
        val merma = ops.warehouse.reasons().first { it.name == "Merma" }.id
        ops.post(DocumentType.SHRINKAGE, admin, listOf(OperationLine(product("Pan de agua"), Qty.units(2))), fromLocationId = area, reasonId = merma)
        val r = ReportsService(db, device).period(0, Long.MAX_VALUE)
        assertEquals(72_000, r.salesCents)
        assertEquals(54_000, r.costOfSalesCents)
        assertEquals(18_000, r.grossProfitCents)
        assertEquals(7_000, r.shrinkageCents) // 2 × 35
        assertEquals("Cerveza lata", r.topSold.first().name)
        assertTrue(r.entriesCents > 0)
        // Malta: nunca llegó al área → no es una alerta allí; Frijoles: 4 < mínimo 5
        val alerts = AlertsService(db, device).stock()
        assertTrue(alerts.none { it.name == "Malta lata" })
        assertTrue(alerts.any { it.name == "Frijoles negros" && !it.soldOut })
    }

    @Test
    fun lasOrdenesDeCompraSeSincronizan() {
        val orders = PurchaseOrderService(db, device)
        val id = orders.create(null, central, "2026-12-10", "Urgente", listOf(OrderLineInput(product("Café molido 250 g"), Qty.units(10), 70_000)), admin).getOrThrow()
        val other = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()).also { DatabaseSeeder.ensureDefaults(it, "CLM-OTRO") }
        val ownerSync = SyncEngine(db, device)
        ownerSync.ensureSelf("Dueña")
        ownerSync.registerDevice("CLM-OTRO", "Otro")
        val r = SyncEngine(other, "CLM-OTRO").joinBusiness(Changeset.fromJson(ownerSync.exportAll().toJson()))
        assertTrue(r.ok, r.error)
        assertEquals(0, r.conflicts)
        val copy = PurchaseOrderService(other, "CLM-OTRO")
        assertEquals("Urgente", copy.byId(id)!!.notes)
        assertEquals(1, copy.lines(id).size)
    }

    @Test
    fun migracionDeV5aV6() {
        val v5 = File("src/commonMain/sqldelight/databases/5.db")
        val copy = File.createTempFile("colmado-v5", ".db").also { v5.copyTo(it, overwrite = true); it.deleteOnExit() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        driver.execute(null, "INSERT INTO location VALUES ('loc1','Central','CENTRAL',1,1,1,NULL,'dev')", 0)
        com.example.colmado.db.ColmadoDatabase.Schema.migrate(driver, 5, 6).value
        val migrated = createDatabase(driver)
        assertNotNull(migrated.locationsQueries.selectById("loc1").executeAsOneOrNull())
        assertNull(migrated.countsQueries.openCountAt("loc1").executeAsOneOrNull())
        assertTrue(migrated.purchasingQueries.orders(10).executeAsList().isEmpty())
        driver.close()
    }
}
