package com.example.colmado

import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentInput
import com.example.colmado.data.DocumentType
import com.example.colmado.data.InventoryService
import com.example.colmado.data.LineInput
import com.example.colmado.data.PaymentInput
import com.example.colmado.data.PaymentMethod
import com.example.colmado.data.PinHasher
import com.example.colmado.data.PostResult
import com.example.colmado.data.Qty
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.UserException
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.data.newId
import com.example.colmado.db.ColmadoDatabase
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var users: UserService
    private lateinit var inventory: InventoryService
    private lateinit var admin: String
    private lateinit var central: String
    private lateinit var area1: String
    private lateinit var unitId: String

    private lateinit var driver: app.cash.sqldelight.db.SqlDriver

    @BeforeTest
    fun setUp() {
        driver = DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()
        db = createDatabase(driver)
        DatabaseSeeder.ensureDefaults(db, device)
        users = UserService(db, device)
        inventory = InventoryService(db, device)
        admin = users.createAdmin("Ana", "1234")
        central = db.locationsQueries.selectByKind("CENTRAL").executeAsOne().id
        area1 = db.locationsQueries.selectByKind("SALES_AREA").executeAsOne().id
        unitId = db.catalogQueries.selectUnits().executeAsList().first { it.abbreviation == "und." }.id
    }

    private fun product(name: String, price: Long = 150, barcode: String? = null): String {
        val id = newId()
        db.catalogQueries.insertProduct(id, name, null, unitId, barcode, 100, price, 0, null, 0, null, 1, 1, device)
        return id
    }

    // ---- Usuarios ----

    @Test
    fun soloPuedeHaberUnAdministrador() {
        assertFailsWith<UserException> { users.createAdmin("Otro", "9999") }
        // Ni siquiera saltándose el servicio: lo impide un índice único de la base de datos
        assertFails { db.usersQueries.insert(newId(), "Otro", "ADMIN", "x", "y", 1, 1, device) }
        assertEquals(1, db.usersQueries.adminCount().executeAsOne())
    }

    @Test
    fun inicioDeSesionConPin() {
        val seller = users.createSeller("Luis", "5678", setOf(SellerPermission.SUSPEND_SALE, SellerPermission.APPLY_DISCOUNT), setOf(area1))
        assertNotNull(users.login(seller, "5678"))
        assertNull(users.login(seller, "0000"))
        assertNull(users.login(admin, "5678"))
        // El PIN no se guarda en claro
        val stored = db.usersQueries.selectById(seller).executeAsOne()
        assertTrue("5678" !in stored.pin_hash)
        // Permisos y áreas del vendedor; el administrador los tiene todos
        val sellerUser = users.login(seller, "5678")!!
        assertEquals(setOf(SellerPermission.SUSPEND_SALE, SellerPermission.APPLY_DISCOUNT), users.permissionsOf(sellerUser))
        assertEquals(SellerPermission.entries.toSet(), users.permissionsOf(users.login(admin, "1234")!!))
        assertEquals(listOf(area1), db.usersQueries.locationsOf(seller).executeAsList().map { it.id })
    }

    @Test
    fun pinValido() {
        assertFailsWith<UserException> { users.createSeller("X", "12") }
        assertFailsWith<UserException> { users.createSeller("X", "12ab") }
        assertFailsWith<UserException> { users.createSeller("X", "1234567") }
    }

    @Test
    fun hashCoincideConPbkdf2Estandar() {
        val salt = PinHasher.newSalt()
        val expected = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec("2468".toCharArray(), salt.encodeToByteArray(), PinHasher.ITERATIONS, 256))
            .encoded.joinToString("") { "%02x".format(it) }
        assertEquals(expected, PinHasher.hash("2468", salt))
    }

    // ---- Inventario ----

    @Test
    fun unaEntradaDe15ProductosEsUnDocumentoY15Movimientos() {
        val products = (1..15).map { product("Producto $it") }
        val result = inventory.post(
            DocumentInput(DocumentType.PURCHASE, admin, products.map { LineInput(it, Qty.units(10), unitCostCents = 100) }, toLocationId = central)
        )
        assertIs<PostResult.Posted>(result)
        assertEquals(15, db.documentsQueries.linesOf(result.documentId).executeAsList().size)
        assertEquals(15, db.movementsQueries.ofDocument(result.documentId).executeAsList().size)
        products.forEach { assertEquals(Qty.units(10), inventory.stockOf(it, central)) }
    }

    @Test
    fun existenciasPorUbicacionYTransferencias() {
        val refresco = product("Refresco")
        inventory.post(DocumentInput(DocumentType.PURCHASE, admin, listOf(LineInput(refresco, Qty.units(500))), toLocationId = central))
        val transfer = inventory.post(
            DocumentInput(DocumentType.TRANSFER, admin, listOf(LineInput(refresco, Qty.units(120))), fromLocationId = central, toLocationId = area1)
        )
        assertIs<PostResult.Posted>(transfer)
        assertEquals(Qty.units(380), inventory.stockOf(refresco, central))
        assertEquals(Qty.units(120), inventory.stockOf(refresco, area1))
        // Una línea de transferencia = salida del origen + entrada en el destino
        val moves = db.movementsQueries.ofDocument(transfer.documentId).executeAsList()
        assertEquals(listOf(-Qty.units(120), Qty.units(120)), moves.map { it.qty_delta_milli }.sorted())
    }

    @Test
    fun laVentaDescuentaDelAreaDeVentaYGuardaElPago() {
        val pan = product("Pan", price = 80)
        inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(pan, Qty.units(30))), toLocationId = area1))
        val sale = inventory.post(
            DocumentInput(
                DocumentType.SALE, admin, listOf(LineInput(pan, Qty.units(3), unitPriceCents = 80)),
                fromLocationId = area1,
                payments = listOf(PaymentInput(PaymentMethod.CASH, 240, receivedCents = 500, changeCents = 260)),
            )
        )
        assertIs<PostResult.Posted>(sale)
        assertEquals(Qty.units(27), inventory.stockOf(pan, area1))
        assertEquals(0, inventory.stockOf(pan, central)) // el almacén central no se toca
        val doc = db.documentsQueries.selectDocument(sale.documentId).executeAsOne()
        assertEquals(240, doc.total_cents)
        assertEquals("CONFIRMED", doc.status)
        assertEquals(260, db.documentsQueries.paymentsOf(sale.documentId).executeAsOne().change_cents)
    }

    @Test
    fun sinExistenciasNoSeGuardaNada() {
        val leche = product("Leche")
        inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(leche, Qty.units(2))), toLocationId = area1))
        val before = db.documentsQueries.documentsOfType("SALE", 100).executeAsList().size
        val result = inventory.post(DocumentInput(DocumentType.SALE, admin, listOf(LineInput(leche, Qty.units(5))), fromLocationId = area1))
        assertIs<PostResult.InsufficientStock>(result)
        assertEquals(Qty.units(2), result.availableMilli)
        // La transacción completa se revirtió: ni documento, ni movimientos, ni cambio de stock
        assertEquals(before, db.documentsQueries.documentsOfType("SALE", 100).executeAsList().size)
        assertEquals(Qty.units(2), inventory.stockOf(leche, area1))
    }

    @Test
    fun anularGeneraMovimientosInversosSinTocarElHistorial() {
        val arroz = product("Arroz")
        inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(arroz, Qty.units(10))), toLocationId = area1))
        val sale = inventory.post(DocumentInput(DocumentType.SALE, admin, listOf(LineInput(arroz, Qty.units(4), 120)), fromLocationId = area1)) as PostResult.Posted
        assertEquals(Qty.units(6), inventory.stockOf(arroz, area1))

        assertIs<PostResult.Posted>(inventory.cancel(sale.documentId, admin, "Error del vendedor"))
        assertEquals(Qty.units(10), inventory.stockOf(arroz, area1))
        val moves = db.movementsQueries.ofDocument(sale.documentId).executeAsList()
        assertEquals(listOf(-Qty.units(4), Qty.units(4)), moves.map { it.qty_delta_milli }.sorted())
        assertEquals("CANCELLED", db.documentsQueries.selectDocument(sale.documentId).executeAsOne().status)
        assertEquals("DOCUMENT_CANCELLED", db.auditQueries.recent(1).executeAsOne().action)
        // No se puede anular dos veces
        assertIs<PostResult.Invalid>(inventory.cancel(sale.documentId, admin, "otra vez"))
    }

    @Test
    fun movimientosYAuditoriaSonInmutables() {
        val p = product("Jabón")
        inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(p, Qty.units(5))), toLocationId = area1))
        db.auditQueries.insert(newId(), 1, admin, "LOGIN", null, null, null, device)
        // Se exige el mensaje del trigger, para no aceptar un fallo por otro motivo
        assertTriggerBlocks("no se pueden modificar") { driver.execute(null, "UPDATE inventory_movement SET qty_delta_milli = 999", 0) }
        assertTriggerBlocks("no se pueden borrar") { driver.execute(null, "DELETE FROM inventory_movement", 0) }
        assertTriggerBlocks("no se puede modificar") { driver.execute(null, "UPDATE audit_log SET action = 'X'", 0) }
        assertTriggerBlocks("no se puede borrar") { driver.execute(null, "DELETE FROM audit_log", 0) }
        assertEquals(Qty.units(5), inventory.stockOf(p, area1))
        assertEquals(1, db.movementsQueries.ofProduct(p, area1, 10).executeAsList().size)
    }

    private fun assertTriggerBlocks(expectedMessage: String, block: () -> Unit) {
        val error = assertFailsWith<Exception> { block() }
        assertTrue(expectedMessage in (error.message ?: ""), "Mensaje inesperado: ${error.message}")
    }

    @Test
    fun clavesForaneasActivas() {
        assertFails { db.stockQueries.ensureRow("producto-que-no-existe", area1, 1) }
    }

    @Test
    fun numeracionConsecutivaPorTipo() {
        val p = product("Café")
        val numbers = (1..3).map {
            (inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(p, Qty.ONE)), toLocationId = area1)) as PostResult.Posted).number
        }
        assertEquals(listOf(1L, 2L, 3L), numbers)
        val firstSale = inventory.post(DocumentInput(DocumentType.SALE, admin, listOf(LineInput(p, Qty.ONE)), fromLocationId = area1)) as PostResult.Posted
        assertEquals(1L, firstSale.number)
    }

    @Test
    fun codigoDeBarrasUnico() {
        product("A", barcode = "750100")
        assertFails { product("B", barcode = "750100") }
    }

    @Test
    fun cantidadesDecimalesEnKilos() {
        val kg = db.catalogQueries.selectUnits().executeAsList().first { it.abbreviation == "kg" }.id
        val queso = newId()
        db.catalogQueries.insertProduct(queso, "Queso", null, kg, null, 0, 650, 0, null, 0, null, 1, 1, device)
        inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(queso, 5_000)), toLocationId = area1)) // 5 kg
        val sale = inventory.post(DocumentInput(DocumentType.SALE, admin, listOf(LineInput(queso, 250, unitPriceCents = 650)), fromLocationId = area1)) // 0,25 kg
        assertIs<PostResult.Posted>(sale)
        assertEquals(4_750, inventory.stockOf(queso, area1))
        assertEquals(162, db.documentsQueries.selectDocument(sale.documentId).executeAsOne().total_cents) // 0,25 × 6,50 = 1,625 → 1,62
    }

    private fun assertFails(block: () -> Unit) {
        kotlin.test.assertFails(block)
    }
}
