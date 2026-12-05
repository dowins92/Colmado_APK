package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.ApplyResult
import com.example.colmado.data.Changeset
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentInput
import com.example.colmado.data.DocumentType
import com.example.colmado.data.InventoryService
import com.example.colmado.data.LineInput
import com.example.colmado.data.LocationService
import com.example.colmado.data.PostResult
import com.example.colmado.data.Qty
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.SyncJson
import com.example.colmado.data.UserService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.data.createDatabase
import com.example.colmado.data.newId
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Dos «móviles» con su propia base en memoria que se sincronizan con paquetes JSON. */
class SyncTest {
    private class Phone(val code: String) {
        val driver = DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()
        val db = createDatabase(driver).also { DatabaseSeeder.ensureDefaults(it, code) }
        val users = UserService(db, code)
        val inventory = InventoryService(db, code)
        val sync = SyncEngine(driver, db, code)
        private val locations = LocationService(db, code)
        val area get() = locations.all().first { it.kind == "SALES_AREA" }.id
        val central get() = locations.all().first { it.kind == "CENTRAL" }.id

        fun stock(product: String, location: String) = inventory.stockOf(product, location)

        /** Pide al otro móvil lo que no ha recibido aún, como hará por Wi-Fi. */
        fun pull(from: Phone): ApplyResult {
            val json = from.sync.exportChanges(sync.receivedFrom(from.code)).toJson()
            return sync.apply(Changeset.fromJson(json))
        }

        fun product(name: String, price: Long, barcode: String? = null): String {
            val id = newId()
            val unit = WarehouseSettings(db, code).units().first { it.name == "Unidad" }.id
            val now = nowMillis()
            db.catalogQueries.insertProduct(id, name, null, unit, barcode, 100, price, 0, null, 0, null, now, now, code)
            return id
        }
    }

    /** La dueña prepara el negocio y la vendedora se une con la copia completa. */
    private fun setUpShop(): Triple<Phone, Phone, Map<String, String>> {
        val owner = Phone("CLM-DUENA")
        val seller = Phone("CLM-VENDEDORA")
        val admin = owner.users.createAdmin("Ana", "1234")
        val luis = owner.users.createSeller("Luis", "5678", setOf(SellerPermission.SUSPEND_SALE), setOf(owner.area))
        val refresco = owner.product("Refresco", 150)
        owner.inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(refresco, Qty.units(50))), toLocationId = owner.central))
        owner.inventory.post(
            DocumentInput(DocumentType.ISSUE, admin, listOf(LineInput(refresco, Qty.units(20))), fromLocationId = owner.central, toLocationId = owner.area)
        )
        owner.sync.ensureSelf("Móvil de Ana")
        assertEquals(2, owner.sync.registerDevice(seller.code, "Móvil de Luis"))

        val join = seller.sync.joinBusiness(Changeset.fromJson(owner.sync.exportAll().toJson()))
        assertTrue(join.ok, join.error)
        assertEquals(0, join.conflicts)
        return Triple(owner, seller, mapOf("admin" to admin, "luis" to luis, "refresco" to refresco))
    }

    @Test
    fun laVendedoraSeUneYRecibeTodo() {
        val (owner, seller, ids) = setUpShop()
        val luis = ids.getValue("luis")
        // Entra con su PIN, con sus permisos y su área
        assertNotNull(seller.users.login(luis, "5678"))
        assertEquals(setOf(SellerPermission.SUSPEND_SALE), seller.users.permissionNamesOf(luis))
        assertEquals(setOf(owner.area), seller.users.locationIdsOf(luis))
        // Las existencias se recalculan a partir de los movimientos
        assertEquals(Qty.units(20), seller.stock(ids.getValue("refresco"), owner.area))
        assertEquals(Qty.units(30), seller.stock(ids.getValue("refresco"), owner.central))
        // Mismo negocio, sin duplicar los datos iniciales de la vendedora
        assertEquals(owner.sync.businessId(), seller.sync.businessId())
        assertEquals(WarehouseSettings(owner.db, owner.code).units().size, WarehouseSettings(seller.db, seller.code).units().size)
        assertEquals(2, seller.sync.deviceNumber())
        assertEquals(1, owner.sync.deviceNumber())
    }

    @Test
    fun lasVentasLleganALaDuenaYNadaSeDuplica() {
        val (owner, seller, ids) = setUpShop()
        val refresco = ids.getValue("refresco")
        val sale = seller.inventory.post(
            DocumentInput(DocumentType.SALE, ids.getValue("luis"), listOf(LineInput(refresco, Qty.units(3), unitPriceCents = 150)), fromLocationId = seller.area)
        )
        assertIs<PostResult.Posted>(sale)

        val r = owner.pull(seller)
        assertTrue(r.ok); assertEquals(0, r.conflicts)
        assertEquals(Qty.units(17), owner.stock(refresco, owner.area))
        assertNotNull(owner.db.documentsQueries.selectDocument(sale.documentId).executeAsOneOrNull())

        // Repetir no cambia nada, y el eco de vuelta tampoco
        assertEquals(0, owner.pull(seller).applied)
        assertEquals(0, seller.pull(owner).applied)
        assertEquals(0, owner.pull(seller).applied)
        assertEquals(Qty.units(17), seller.stock(refresco, seller.area))
        assertEquals(Qty.units(17), owner.stock(refresco, owner.area))
    }

    @Test
    fun laDuenaDaSalidaYCambiaPreciosDuranteElDia() {
        val (owner, seller, ids) = setUpShop()
        val refresco = ids.getValue("refresco")
        val admin = ids.getValue("admin")
        owner.inventory.post(
            DocumentInput(DocumentType.ISSUE, admin, listOf(LineInput(refresco, Qty.units(10))), fromLocationId = owner.central, toLocationId = owner.area)
        )
        val malta = owner.product("Malta", 120)
        owner.inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(malta, Qty.units(12))), toLocationId = owner.area))
        owner.db.catalogQueries.updatePrice(175, 100, nowMillis(), refresco)

        assertTrue(seller.pull(owner).ok)
        assertEquals(Qty.units(30), seller.stock(refresco, seller.area))
        assertEquals(Qty.units(12), seller.stock(malta, seller.area)) // producto nuevo, con sus existencias
        assertEquals(175, seller.db.catalogQueries.selectProductById(refresco).executeAsOne().price_cents)
    }

    @Test
    fun siLosDosEditanGanaElUltimoCambio() {
        val (owner, seller, ids) = setUpShop()
        val refresco = ids.getValue("refresco")
        owner.db.catalogQueries.updatePrice(160, 100, nowMillis(), refresco)
        seller.db.catalogQueries.updatePrice(180, 100, nowMillis(), refresco) // más tarde
        seller.pull(owner); owner.pull(seller); seller.pull(owner)
        assertEquals(180, owner.db.catalogQueries.selectProductById(refresco).executeAsOne().price_cents)
        assertEquals(180, seller.db.catalogQueries.selectProductById(refresco).executeAsOne().price_cents)
    }

    @Test
    fun unaAnulacionSiempreGana() {
        val (owner, seller, ids) = setUpShop()
        val refresco = ids.getValue("refresco")
        val sale = seller.inventory.post(
            DocumentInput(DocumentType.SALE, ids.getValue("luis"), listOf(LineInput(refresco, Qty.units(5), unitPriceCents = 150)), fromLocationId = seller.area)
        ) as PostResult.Posted
        owner.pull(seller)
        assertIs<PostResult.Posted>(owner.inventory.cancel(sale.documentId, ids.getValue("admin"), "Error del cliente"))
        seller.pull(owner)
        assertEquals("CANCELLED", seller.db.documentsQueries.selectDocument(sale.documentId).executeAsOne().status)
        assertEquals(Qty.units(20), seller.stock(refresco, seller.area))
        assertEquals(Qty.units(20), owner.stock(refresco, owner.area))
    }

    @Test
    fun losPermisosQueCambiaLaDuenaLleganALaVendedora() {
        val (owner, seller, ids) = setUpShop()
        val luis = ids.getValue("luis")
        owner.users.setPermissions(luis, setOf(SellerPermission.APPLY_DISCOUNT, SellerPermission.BUY_CURRENCY), ids.getValue("admin"))
        seller.pull(owner)
        assertEquals(setOf(SellerPermission.APPLY_DISCOUNT, SellerPermission.BUY_CURRENCY), seller.users.permissionNamesOf(luis))
    }

    @Test
    fun unCodigoDeBarrasRepetidoQuedaComoConflictoSinRomperNada() {
        val (owner, seller, _) = setUpShop()
        owner.product("Galletas", 90, barcode = "750123")
        seller.product("Galletas María", 95, barcode = "750123")
        val r = seller.pull(owner)
        assertTrue(r.ok)
        assertEquals(1, r.conflicts)
        assertEquals(1, seller.db.syncQueries.openConflicts().executeAsList().size)
    }

    @Test
    fun noSeMezclanNegociosDistintos() {
        val (owner, _, _) = setUpShop()
        val other = Phone("CLM-OTRO")
        other.users.createAdmin("Pedro", "4321")
        assertNull(other.sync.apply(owner.sync.exportChanges(0)).let { if (it.ok) "mezcló" else null })
        // Un móvil con datos propios no puede unirse a otro negocio
        assertTrue(!other.sync.joinBusiness(owner.sync.exportAll()).ok)
    }

    @Test
    fun jsonIdaYVuelta() {
        val data = mapOf("a" to "ñ \"comillas\" \n línea", "n" to -42L, "d" to 1.5, "b" to true, "z" to null, "l" to listOf(1L, "x"))
        assertEquals(data, SyncJson.decode(SyncJson.encode(data)))
    }

    @Test
    fun migracionDeV4aV5RegistraLosCambios() {
        val v4 = File("src/commonMain/sqldelight/databases/4.db")
        val copy = File.createTempFile("colmado-v4", ".db").also { v4.copyTo(it, overwrite = true); it.deleteOnExit() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        driver.execute(null, "INSERT INTO location VALUES ('loc1','Área vieja','SALES_AREA',1,1,1,NULL,'dev')", 0)
        ColmadoDatabase.Schema.migrate(driver, 4, 5).value
        val migrated = createDatabase(driver)
        assertEquals("Área vieja", migrated.locationsQueries.selectById("loc1").executeAsOne().name)
        migrated.locationsQueries.rename("Área 1", 2, "loc1")
        assertEquals(1, migrated.syncQueries.changesBetween(0, Long.MAX_VALUE).executeAsList().size)
        driver.close()
    }
}
