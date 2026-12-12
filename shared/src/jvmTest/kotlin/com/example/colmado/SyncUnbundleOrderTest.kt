package com.example.colmado

import com.example.colmado.data.Changeset
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.UnbundleService
import com.example.colmado.data.UserService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Una caja que se desagrega apunta a su producto suelto, creado después. Al sincronizar, la caja no
 * puede quedarse fuera por llegar antes que su suelto (antes se perdían la caja y sus movimientos).
 */
class SyncUnbundleOrderTest {
    private val pcCode = "CLM-PC00-0000-0000-0001"
    private val phoneCode = "CLM-MOVL-0000-0000-0002"

    private fun newDb(code: String): ColmadoDatabase =
        createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()).also { DatabaseSeeder.ensureDefaults(it, code) }

    private class Shop(val db: ColmadoDatabase, val box: String, val loose: String, val central: String, val area: String)

    /** El PC: la caja existe antes que su suelto; se compran 5 cajas y 2 van al área. */
    private fun shop(): Shop {
        val db = newDb(pcCode)
        val admin = UserService(db, pcCode).createAdmin("Ana", "1234")
        val warehouse = WarehouseSettings(db, pcCode)
        warehouse.addUnit("Caja", "caja", false, admin)
        val caja = warehouse.units().first { it.name == "Caja" }.id
        val ops = OperationsService(db, pcCode)
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        val area = ops.locations().first { it.kind == "SALES_AREA" }.id
        val box = ProductService(db, pcCode).create(ProductInput("Cigarros Criollos", null, caja, null, 0, 40_000, 0, false, null), admin).getOrThrow()
        ops.post(DocumentType.PURCHASE, admin, listOf(OperationLine(box, 5_000, 30_000)), toLocationId = central)
        Thread.sleep(5) // el suelto se crea después que la caja
        val loose = UnbundleService(db, pcCode).enable(box, 20_000, admin).getOrThrow()
        ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(box, 2_000)), fromLocationId = central, toLocationId = area)
        SyncEngine(db, pcCode).ensureSelf("PC")
        return Shop(db, box, loose, central, area)
    }

    private fun assertSameStock(s: Shop, phone: ColmadoDatabase) {
        val ops = OperationsService(phone, phoneCode)
        assertEquals(3_000, ops.stockOf(s.box, s.central))
        assertEquals(2_000, ops.stockOf(s.box, s.area))
        assertEquals(s.loose, ProductService(phone, phoneCode).byId(s.box)!!.unbundle_into_id)
        assertTrue(SyncEngine(phone, phoneCode).openConflicts().isEmpty(), SyncEngine(phone, phoneCode).openConflicts().joinToString { it.table_name + ": " + it.reason })
    }

    @Test
    fun laCajaLlegaAunqueSeEnvieAntesQueSuSuelto() {
        val s = shop()
        val full = SyncEngine(s.db, pcCode).exportAll()
        // Como lo enviaba una versión anterior: los productos por fecha de creación (la caja primero)
        val oldOrder = full.tables.mapValues { (t, rows) -> if (t == "product") rows.sortedBy { it["created_at"] as Long } else rows }
        assertEquals(s.box, oldOrder.getValue("product").first { it["id"] == s.box || it["id"] == s.loose }["id"])
        val phone = newDb(phoneCode)
        assertTrue(SyncEngine(phone, phoneCode).joinBusiness(Changeset(full.businessId, full.fromDevice, full.toSeq, true, oldOrder)).ok)
        assertSameStock(s, phone)
    }

    @Test
    fun alExportarElSueltoVaAntesQueLaCaja() {
        val s = shop()
        val ids = SyncEngine(s.db, pcCode).exportAll().tables.getValue("product").map { it["id"] }
        assertTrue(ids.indexOf(s.loose) < ids.indexOf(s.box))
    }

    @Test
    fun unMovilConConflictosGuardadosSeRecuperaSolo() {
        val s = shop()
        val full = SyncEngine(s.db, pcCode).exportAll()
        // El móvil recibió el negocio sin el suelto: la caja y sus movimientos quedaron como conflictos
        val withoutLoose = full.tables.mapValues { (t, rows) -> if (t == "product") rows.filter { it["id"] != s.loose } else rows }
        val phone = newDb(phoneCode)
        val engine = SyncEngine(phone, phoneCode)
        engine.joinBusiness(Changeset(full.businessId, full.fromDevice, full.toSeq, true, withoutLoose))
        assertTrue(engine.openConflicts().isNotEmpty())
        assertEquals(0, OperationsService(phone, phoneCode).stockOf(s.box, s.central))
        // Llega el suelto (o cualquier otro intercambio): lo que había fallado se aplica y queda resuelto
        val loose = full.tables.getValue("product").filter { it["id"] == s.loose }
        engine.apply(Changeset(full.businessId, pcCode, full.toSeq, false, mapOf("product" to loose)))
        assertSameStock(s, phone)
    }
}
