package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.LocationService
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.ProductionService
import com.example.colmado.data.SampleData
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
import kotlin.test.assertTrue

/** Área de Elaboración: fichas de costo, producción con consumo real y salida a la venta. */
class ProductionTest {
    private val device = "CLM-TEST-0000-0000-0000"

    @Test
    fun fichaDeCostoProduccionYSalidaALaVenta() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        val ops = OperationsService(db, device)
        val products = ProductService(db, device)
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val area = ops.locations().first { it.kind == "SALES_AREA" }.id

        // Área de elaboración y un producto elaborado: congrí (ración)
        assertEquals(null, LocationService(db, device).add("Cocina", "PRODUCTION", admin))
        val cocina = ops.locations().first { it.kind == "PRODUCTION" }.id
        val unit = WarehouseSettings(db, device).units().first().id
        val congri = products.create(ProductInput("Congrí (ración)", null, unit, null, 0, 15_000, 0, false, null), admin).getOrThrow()
        val arroz = products.all().first { it.name == "Arroz" }
        val frijol = products.all().first { it.name == "Frijoles negros" }

        // Ficha: un lote rinde 4 raciones con 1 lb de arroz y 0,5 lb de frijoles; gastos 100 + 50 + 50; margen 30 %
        val service = ProductionService(db, device)
        val blank = service.blank(congri)!!.copy(yieldMilli = 4_000, laborCents = 10_000, energyCents = 5_000, otherCents = 5_000, marginBp = 3_000)
        val sheet = service.withItems(blank, listOf(arroz.id to 1_000L, frijol.id to 500L))
        val materials = arroz.cost_cents + frijol.cost_cents / 2
        assertEquals(materials, sheet.materialsCents)
        assertEquals(materials + 20_000, sheet.batchCostCents)
        assertEquals((materials + 20_000) / 4, sheet.unitCostCents)
        val id = service.save(sheet, admin).getOrThrow()
        val saved = assertNotNull(service.sheet(id))
        assertEquals(2, saved.items.size)
        // Un producto no puede ser materia prima de sí mismo
        assertTrue(service.save(service.withItems(saved, listOf(congri to 1_000L)), admin).isFailure)

        // Sin materias primas en la cocina no se puede producir
        assertIs<OperationResult.Failed>(service.produce(saved, cocina, 8_000, emptyMap(), admin))

        // Salida del almacén a la cocina (2 lb de arroz y 1 lb de frijoles)
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(arroz.id, 2_000), OperationLine(frijol.id, 1_000)), fromLocationId = central, toLocationId = cocina))

        // Producen 8 raciones (2 lotes); se usó un poco más de arroz que lo de la ficha
        val needs = service.needs(saved, 8_000, cocina)
        assertEquals(2_000, needs.first { it.productId == arroz.id }.plannedMilli)
        assertEquals(1_000, needs.first { it.productId == frijol.id }.plannedMilli)
        assertIs<OperationResult.Failed>(service.produce(saved, cocina, 8_000, mapOf(arroz.id to 2_100L), admin)) // no hay 2,1 lb
        val done = service.produce(saved, cocina, 8_000, mapOf(arroz.id to 1_900L), admin)
        assertIs<OperationResult.Done>(done)
        assertTrue(done.number.startsWith("PRO-"))
        assertEquals(100, ops.stockOf(arroz.id, cocina))
        assertEquals(0, ops.stockOf(frijol.id, cocina))
        assertEquals(8_000, ops.stockOf(congri, cocina))
        // Costo real = 1,9 lb de arroz + 1 lb de frijoles + gastos de 2 lotes, entre 8 raciones
        val expectedUnit = ((arroz.cost_cents * 1_900 / 1_000 + frijol.cost_cents + 40_000) * 1_000 + 4_000) / 8_000
        assertEquals(expectedUnit, products.byId(congri)!!.cost_cents)

        // Reporte: lo producido y el consumo según ficha frente al real
        val report = service.report(0, Long.MAX_VALUE)
        assertEquals(8_000, report.produced.single().qtyMilli)
        val rice = report.consumption.first { it.productId == arroz.id }
        assertEquals(2_000, rice.plannedMilli)
        assertEquals(1_900, rice.actualMilli)
        assertEquals(-100, rice.differenceMilli)
        assertEquals(1, service.productions(0, Long.MAX_VALUE).size)

        // El elaborado sale de la cocina al área de venta
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(congri, 6_000)), fromLocationId = cocina, toLocationId = area))
        assertEquals(6_000, ops.stockOf(congri, area))
        assertEquals(2_000, ops.stockOf(congri, cocina))

        // Precio sugerido = costo unitario + 30 %
        service.applySuggestedPrice(saved, admin)
        assertEquals(saved.suggestedPriceCents, products.byId(congri)!!.price_cents)
    }

    @Test
    fun migracionDeV10aV11ConservaDocumentosYReferencias() {
        val v10 = File("src/commonMain/sqldelight/databases/10.db")
        val copy = File.createTempFile("colmado-v10", ".db").also { v10.copyTo(it, overwrite = true); it.deleteOnExit() }
        // Como en la app: se migra con las claves foráneas desactivadas y después se activan
        val d = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('u','Ana','ADMIN','h','s',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO location VALUES ('a','Área','SALES_AREA',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO category(id, name, parent_id, created_at, updated_at, deleted_at, origin_device) VALUES ('c','Cat',NULL,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO unit(id, name, abbreviation, allows_decimals, created_at, updated_at, deleted_at, origin_device) VALUES ('un','Unidad','und.',0,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO product(id, name, category_id, unit_id, barcode, cost_cents, price_cents, min_stock_milli, max_stock_milli, favorite, image_path, active, created_at, updated_at, deleted_at, origin_device) VALUES ('p','Pan',NULL,'un',NULL,10,50,0,NULL,0,NULL,1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO document(id, type, number, status, location_from_id, user_id, created_at, updated_at, origin_device) VALUES ('d','SALE',1,'CONFIRMED','a','u',1,1,'dev')", 0)
        d.execute(null, "INSERT INTO document_line(id, document_id, line_no, product_id, qty_milli, created_at, origin_device) VALUES ('l','d',1,'p',-1000,1,'dev')", 0)
        d.execute(null, "INSERT INTO payment(id, document_id, method, amount_cents, created_at, origin_device) VALUES ('pa','d','CASH',50,1,'dev')", 0)
        d.execute(null, "INSERT INTO inventory_movement(id, document_id, document_line_id, product_id, location_id, qty_delta_milli, balance_after_milli, user_id, created_at, origin_device) VALUES ('m','d','l','p','a',-1000,-1000,'u',1,'dev')", 0)

        ColmadoDatabase.Schema.migrate(d, 10, ColmadoDatabase.Schema.version).value
        d.execute(null, "PRAGMA foreign_keys = ON", 0)

        // Todo sigue ahí y las referencias apuntan a las tablas nuevas
        val bad = d.executeQuery(null, "PRAGMA foreign_key_check", { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getString(0) else null) }, 0).value
        assertEquals(null, bad)
        val sql = d.executeQuery(null, "SELECT group_concat(name, ' ') FROM sqlite_master WHERE instr(sql, 'location_v1') > 0 OR instr(sql, 'document_v1') > 0", { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getString(0) else null) }, 0).value
        assertEquals(null, sql, "Quedó alguna referencia a las tablas viejas")
        val db = createDatabase(d)
        assertEquals(50, db.documentsQueries.paymentsOf("d").executeAsOne().amount_cents)
        assertEquals("SALE", db.documentsQueries.selectDocument("d").executeAsOne().type)
        // Admite las ubicaciones y documentos nuevos, y siguen sincronizándose
        d.execute(null, "INSERT INTO location VALUES ('k','Cocina','PRODUCTION',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO document(id, type, number, status, location_to_id, user_id, created_at, updated_at, origin_device) VALUES ('pr','PRODUCTION',1,'CONFIRMED','k','u',2,2,'dev')", 0)
        d.execute(null, "INSERT INTO payment(id, document_id, method, amount_cents, created_at, origin_device) VALUES ('pb','d','CASH',10,1,'dev')", 0)
        val outbox = d.executeQuery(null, "SELECT count(*) FROM sync_outbox WHERE table_name IN ('location','document') AND row_id IN ('k','pr')", { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getLong(0) else 0L) }, 0).value
        assertEquals(2L, outbox)
    }
}
