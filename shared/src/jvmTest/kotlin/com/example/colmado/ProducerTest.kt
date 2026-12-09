package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.Changeset
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.LocationService
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductionService
import com.example.colmado.data.SampleData
import com.example.colmado.data.SupplyRequestService
import com.example.colmado.data.SupplyStatus
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.UserRole
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.data.roleLabel
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rol elaborador (v12): su área, pedidos de materias primas, envío a venta y sincronización. */
class ProducerTest {
    private val device = "CLM-TEST-0000-0000-0000"

    private class Shop(code: String) {
        val driver = DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()
        val db = createDatabase(driver).also { DatabaseSeeder.ensureDefaults(it, code) }
        val sync = SyncEngine(driver, db, code)
    }

    @Test
    fun elElaboradorPideProduceYEnviaAVenta() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val users = UserService(db, device)
        val admin = users.createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        val ops = OperationsService(db, device)
        assertNull(LocationService(db, device).add("Cocina", "PRODUCTION", admin))
        val cocina = ops.locations().first { it.kind == "PRODUCTION" }.id
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val venta = ops.locations().first { it.kind == "SALES_AREA" }.id
        val arroz = ops.locations().let { com.example.colmado.data.ProductService(db, device).all().first { it.name == "Arroz" } }

        // El elaborador trabaja en la cocina; no tiene permisos del mostrador
        val pedro = users.createProducer("Pedro", "4321", setOf(cocina))
        val user = assertNotNull(users.login(pedro, "4321"))
        assertEquals(UserRole.PRODUCER.name, user.role)
        assertEquals("Elaborador", roleLabel(user.role))
        assertEquals(listOf(cocina), users.salesAreasOf(user).map { it.id })
        assertTrue(users.permissionsOf(user).isEmpty())
        assertTrue(users.sellers().any { it.id == pedro })

        // Pide 3 lb de arroz; el pedido queda pendiente
        val requests = SupplyRequestService(db, device)
        assertTrue(requests.create(venta, listOf(arroz.id to 1_000L), null, pedro).isFailure) // solo áreas de elaboración
        val id = requests.create(cocina, listOf(arroz.id to 3_000L), "Para el congrí", pedro).getOrThrow()
        val pending = assertNotNull(requests.byId(id))
        assertEquals(SupplyStatus.PENDING.name, pending.status)
        assertTrue(requests.number(pending).startsWith("PED-"))
        assertEquals(1, requests.pending().size)

        // La administradora lo atiende mandando solo 2 lb: sale del almacén y llega a la cocina
        val before = ops.stockOf(arroz.id, central)
        val line = requests.lines(id).single()
        val served = requests.serve(id, central, mapOf(line.id to 2_000L), admin)
        assertIs<OperationResult.Done>(served)
        assertTrue(served.number.startsWith("SAL-"))
        assertEquals(before - 2_000, ops.stockOf(arroz.id, central))
        assertEquals(2_000, ops.stockOf(arroz.id, cocina))
        val closed = requests.byId(id)!!
        assertEquals(SupplyStatus.SERVED.name, closed.status)
        assertEquals(served.documentId, closed.document_id)
        assertTrue(requests.pending().isEmpty())
        // Ya no se puede atender, rechazar ni cancelar
        assertIs<OperationResult.Failed>(requests.serve(id, central, emptyMap(), admin))
        assertEquals("Este pedido ya está cerrado", requests.cancel(id, pedro))

        // Otro pedido: rechazado con motivo; otro, cancelado por quien lo pidió
        val second = requests.create(cocina, listOf(arroz.id to 500L), null, pedro).getOrThrow()
        assertEquals("Indica el motivo", requests.reject(second, " ", admin))
        assertNull(requests.reject(second, "No queda arroz", admin))
        assertEquals("No queda arroz", requests.byId(second)!!.answer)
        val third = requests.create(cocina, listOf(arroz.id to 500L), null, pedro).getOrThrow()
        assertNull(requests.cancel(third, pedro))
        assertEquals(SupplyStatus.CANCELLED.name, requests.byId(third)!!.status)

        // Lo que hay en la cocina, y el envío a venta: solo desde un área de elaboración a una de venta
        val production = ProductionService(db, device)
        assertEquals(2_000, production.stockAt(cocina).single { it.productId == arroz.id }.qtyMilli)
        assertIs<OperationResult.Failed>(production.sendToSale(central, venta, listOf(arroz.id to 100L), pedro))
        assertIs<OperationResult.Failed>(production.sendToSale(cocina, central, listOf(arroz.id to 100L), pedro))
        assertIs<OperationResult.Failed>(production.sendToSale(cocina, venta, listOf(arroz.id to 0L), pedro))
        val ventaBefore = ops.stockOf(arroz.id, venta)
        val sent = production.sendToSale(cocina, venta, listOf(arroz.id to 500L), pedro)
        assertIs<OperationResult.Done>(sent)
        assertEquals(1_500, ops.stockOf(arroz.id, cocina))
        assertEquals(ventaBefore + 500, ops.stockOf(arroz.id, venta))
        assertEquals(DocumentType.ISSUE.name, ops.document(sent.documentId)!!.type)
    }

    @Test
    fun elPedidoDelMovilDeLaCocinaLlegaALaTiendaYVuelveAtendido() {
        val owner = Shop("CLM-DUENA")
        val kitchen = Shop("CLM-COCINA")
        val admin = UserService(owner.db, "CLM-DUENA").createAdmin("Ana", "1234")
        SampleData.load(owner.db, "CLM-DUENA", admin).getOrThrow()
        assertNull(LocationService(owner.db, "CLM-DUENA").add("Cocina", "PRODUCTION", admin))
        val ops = OperationsService(owner.db, "CLM-DUENA")
        val cocina = ops.locations().first { it.kind == "PRODUCTION" }.id
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val pedro = UserService(owner.db, "CLM-DUENA").createProducer("Pedro", "4321", setOf(cocina))
        owner.sync.ensureSelf("PC de Ana")
        owner.sync.registerDevice("CLM-COCINA", "Móvil de la cocina")
        assertTrue(kitchen.sync.joinBusiness(Changeset.fromJson(owner.sync.exportAll().toJson())).ok)

        // El elaborador entra en el móvil de la cocina y pide arroz
        assertNotNull(UserService(kitchen.db, "CLM-COCINA").login(pedro, "4321"))
        val arroz = com.example.colmado.data.ProductService(kitchen.db, "CLM-COCINA").all().first { it.name == "Arroz" }
        val kitchenRequests = SupplyRequestService(kitchen.db, "CLM-COCINA")
        val id = kitchenRequests.create(cocina, listOf(arroz.id to 1_000L), null, pedro).getOrThrow()

        // Llega a la tienda, la dueña lo atiende y la respuesta vuelve a la cocina con la mercancía
        assertTrue(owner.sync.apply(Changeset.fromJson(kitchen.sync.exportChanges(owner.sync.receivedFrom("CLM-COCINA")).toJson())).ok)
        val ownerRequests = SupplyRequestService(owner.db, "CLM-DUENA")
        assertEquals(listOf(id), ownerRequests.pending().map { it.id })
        assertEquals(1, ownerRequests.lines(id).size)
        assertIs<OperationResult.Done>(ownerRequests.serve(id, central, emptyMap(), admin))
        assertTrue(kitchen.sync.apply(Changeset.fromJson(owner.sync.exportChanges(kitchen.sync.receivedFrom("CLM-DUENA")).toJson())).ok)
        assertEquals(SupplyStatus.SERVED.name, kitchenRequests.byId(id)!!.status)
        assertEquals(1_000, OperationsService(kitchen.db, "CLM-COCINA").stockOf(arroz.id, cocina))
    }

    @Test
    fun soloSeEliminaUnaUbicacionVaciaYSinPendientes() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val users = UserService(db, device)
        val admin = users.createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        val locations = LocationService(db, device)
        val ops = OperationsService(db, device)
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val venta = ops.locations().first { it.kind == "SALES_AREA" }.id
        assertNull(locations.add("Cocina", "PRODUCTION", admin))
        val cocina = ops.locations().first { it.kind == "PRODUCTION" }.id
        val pedro = users.createProducer("Pedro", "4321", setOf(cocina))
        val arroz = com.example.colmado.data.ProductService(db, device).all().first { it.name == "Arroz" }

        assertEquals("El almacén central no se puede eliminar", locations.remove(central, admin))
        assertEquals("Debe quedar al menos un área de venta", locations.remove(venta, admin))
        // Con mercancía o con un pedido pendiente no se puede
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(arroz.id, 1_000)), fromLocationId = central, toLocationId = cocina))
        assertTrue(locations.remove(cocina, admin)!!.startsWith("Todavía hay mercancía"))
        assertIs<OperationResult.Done>(ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(arroz.id, 1_000)), fromLocationId = cocina, toLocationId = venta))
        val req = SupplyRequestService(db, device).create(cocina, listOf(arroz.id to 500L), null, pedro).getOrThrow()
        assertTrue(locations.remove(cocina, admin)!!.startsWith("Hay pedidos"))
        assertNull(SupplyRequestService(db, device).cancel(req, pedro))
        // Vacía: se elimina, el elaborador deja de tenerla y su historial sigue
        assertNull(locations.remove(cocina, admin))
        assertTrue(locations.all().none { it.id == cocina })
        assertTrue(users.locationIdsOf(pedro).isEmpty())
        assertNotNull(db.locationsQueries.selectById(cocina).executeAsOne().deleted_at)
    }

    @Test
    fun migracionDeV11aV12ConservaUsuariosYReferencias() {
        val v11 = File("src/commonMain/sqldelight/databases/11.db")
        val copy = File.createTempFile("colmado-v11", ".db").also { v11.copyTo(it, overwrite = true); it.deleteOnExit() }
        val d = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('u','Ana','ADMIN','h','s',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('v','Luis','SELLER','h','s',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO location VALUES ('a','Área','SALES_AREA',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO user_location(user_id, location_id) VALUES ('v','a')", 0)
        d.execute(null, "INSERT INTO user_permission(user_id, permission) VALUES ('v','SUSPEND_SALE')", 0)
        d.execute(null, "INSERT INTO document(id, type, number, status, location_from_id, user_id, created_at, updated_at, origin_device) VALUES ('d','SALE',1,'CONFIRMED','a','v',1,1,'dev')", 0)

        ColmadoDatabase.Schema.migrate(d, 11, ColmadoDatabase.Schema.version).value
        d.execute(null, "PRAGMA foreign_keys = ON", 0)

        val bad = d.executeQuery(null, "PRAGMA foreign_key_check", { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getString(0) else null) }, 0).value
        assertNull(bad)
        val stale = d.executeQuery(null, "SELECT group_concat(name, ' ') FROM sqlite_master WHERE instr(sql, 'app_user_v1') > 0", { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getString(0) else null) }, 0).value
        assertNull(stale, "Quedó alguna referencia a la tabla vieja")
        val db = createDatabase(d)
        val users = UserService(db, "dev")
        assertEquals("Luis", users.sellers().single().name)
        assertEquals(setOf("a"), users.locationIdsOf("v"))
        assertEquals("v", db.documentsQueries.selectDocument("d").executeAsOne().user_id)
        // Admite elaboradores, sigue habiendo un único administrador y los cambios se sincronizan
        d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('p','Pedro','PRODUCER','h','s',1,2,2,NULL,'dev')", 0)
        assertTrue(runCatching { d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('x','Otro','ADMIN','h','s',1,2,2,NULL,'dev')", 0) }.isFailure)
        val outbox = d.executeQuery(null, "SELECT count(*) FROM sync_outbox WHERE table_name = 'app_user' AND row_id = 'p'", { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getLong(0) else 0L) }, 0).value
        assertEquals(1L, outbox)
    }
}
