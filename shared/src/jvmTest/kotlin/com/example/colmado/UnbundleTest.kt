package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.CashService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.IpvService
import com.example.colmado.data.Nomenclators
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.UnbundleService
import com.example.colmado.data.UserService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Desagregación (v14): la caja entra y sale en cajas; los sueltos, en unidades, con su propio precio. */
class UnbundleTest {
    private val device = "CLM-TEST-0000-0000-0000"

    @Test
    fun salidaDesagregadaYDesagregarEnElArea() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        val warehouse = WarehouseSettings(db, device)
        warehouse.addUnit("Caja", "caja", false, admin)
        val caja = warehouse.units().first { it.name == "Caja" }.id
        val products = ProductService(db, device)
        val ops = OperationsService(db, device)
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val area = ops.locations().first { it.kind == "SALES_AREA" }.id
        val box = products.create(ProductInput("Cigarros Popular (caja de 10)", null, caja, null, 0, 40_000, 0, false, null), admin).getOrThrow()

        // Se compra en cajas: 5 cajas a $350
        assertIs<OperationResult.Done>(ops.post(DocumentType.PURCHASE, admin, listOf(OperationLine(box, 5_000, 35_000)), toLocationId = central))
        val service = UnbundleService(db, device)
        assertTrue(service.enable(box, 1_000, admin).isFailure)
        val loose = service.enable(box, 10_000, admin).getOrThrow()
        val info = assertNotNull(service.infoOf(box))
        assertEquals("Cigarros Popular (suelto)", info.looseName)
        assertEquals(box, service.boxOf(loose)!!.boxId)
        assertEquals(3_500, products.byId(loose)!!.cost_cents) // $350 ÷ 10
        assertEquals(0, products.byId(loose)!!.price_cents) // el precio del suelto lo pone la dueña
        assertEquals(loose, service.enable(box, 10_000, admin).getOrThrow()) // no crea otro

        // Salida al área: 2 cajas enteras y 1 desagregada
        val r = service.issue(central, area, listOf(OperationLine(box, 2_000)), emptySet(), admin)
        assertIs<OperationResult.Done>(r)
        val r2 = service.issue(central, area, listOf(OperationLine(box, 1_000)), setOf(box), admin)
        assertIs<OperationResult.Done>(r2)
        assertTrue(r2.number.contains("SAL-") && r2.number.contains("DES-"))
        assertEquals(2_000, ops.stockOf(box, central))
        assertEquals(2_000, ops.stockOf(box, area))   // la desagregada ya no está como caja
        assertEquals(10_000, ops.stockOf(loose, area))

        // Luego se desagrega otra caja en el área; no se puede desagregar lo que no hay
        assertIs<OperationResult.Done>(service.unbundle(area, box, 1_000, admin))
        assertEquals(1_000, ops.stockOf(box, area))
        assertEquals(20_000, ops.stockOf(loose, area))
        assertIs<OperationResult.Failed>(service.unbundle(area, box, 5_000, admin))
        assertIs<OperationResult.Failed>(service.unbundle(area, box, 500, admin)) // solo cajas enteras
        // Si la desagregación falla, la salida tampoco se registra
        assertIs<OperationResult.Failed>(service.issue(central, area, listOf(OperationLine(box, 9_000)), setOf(box), admin))
        assertEquals(2_000, ops.stockOf(box, central))

        service.disable(box, admin)
        assertNull(service.infoOf(box))
        assertNotNull(products.byId(loose))
    }

    @Test
    fun elIpvMuestraLaDesagregacion() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        val warehouse = WarehouseSettings(db, device)
        val unit = warehouse.units().first().id
        val products = ProductService(db, device)
        val ops = OperationsService(db, device)
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val area = ops.locations().first { it.kind == "SALES_AREA" }.id
        val box = products.create(ProductInput("Cerveza Cristal (caja de 24)", null, unit, null, 0, 600_000, 0, false, null), admin).getOrThrow()
        ops.post(DocumentType.PURCHASE, admin, listOf(OperationLine(box, 3_000, 480_000)), toLocationId = central)
        val service = UnbundleService(db, device)
        val loose = service.enable(box, 24_000, admin).getOrThrow()
        val cash = CashService(db, device)
        val session = cash.open(area, 0, admin).getOrThrow()
        service.issue(central, area, listOf(OperationLine(box, 2_000)), emptySet(), admin)
        service.unbundle(area, box, 1_000, admin)
        val ipv = IpvService(db, device).of(session)!!
        val boxRow = ipv.rows.first { it.productId == box }
        val looseRow = ipv.rows.first { it.productId == loose }
        assertEquals(2_000, boxRow.entriesMilli)
        assertEquals(-1_000, boxRow.otherMilli)
        assertEquals(1_000, boxRow.finalMilli)
        assertEquals(24_000, looseRow.entriesMilli)
        assertEquals(24_000, looseRow.finalMilli)
    }

    @Test
    fun migracionDeV13aV14() {
        val v13 = File("src/commonMain/sqldelight/databases/13.db")
        val copy = File.createTempFile("colmado-v13", ".db").also { v13.copyTo(it, overwrite = true); it.deleteOnExit() }
        val d = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('u','Ana','ADMIN','h','s',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO location VALUES ('c','Central','CENTRAL',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO document(id, type, number, status, location_to_id, user_id, created_at, updated_at, origin_device, currency_code, exchange_rate_micro) VALUES ('d','PURCHASE',1,'CONFIRMED','c','u',1,1,'dev','USD',330000000)", 0)
        ColmadoDatabase.Schema.migrate(d, 13, ColmadoDatabase.Schema.version).value
        d.execute(null, "PRAGMA foreign_keys = ON", 0)
        val bad = d.executeQuery(null, "PRAGMA foreign_key_check", { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getString(0) else null) }, 0).value
        assertNull(bad)
        val db = createDatabase(d)
        val doc = db.documentsQueries.selectDocument("d").executeAsOne()
        assertEquals("USD", doc.currency_code)
        assertEquals(330_000_000, doc.exchange_rate_micro)
        d.execute(null, "INSERT INTO document(id, type, number, status, location_to_id, user_id, created_at, updated_at, origin_device) VALUES ('x','UNBUNDLE',1,'CONFIRMED','c','u',2,2,'dev')", 0)
        assertTrue(Nomenclators.prefixes.containsKey(DocumentType.UNBUNDLE))
    }
}
