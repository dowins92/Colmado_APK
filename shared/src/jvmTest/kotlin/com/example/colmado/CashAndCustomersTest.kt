package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.CashService
import com.example.colmado.data.Changeset
import com.example.colmado.data.CustomerService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.PaymentMethod
import com.example.colmado.data.ReturnItem
import com.example.colmado.data.ReturnsService
import com.example.colmado.data.SalesService
import com.example.colmado.data.SampleData
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.UserService
import com.example.colmado.data.Qty
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import com.example.colmado.ui.ventas.mostrador.PaymentMethod as UiPayment
import java.io.File
import java.util.Properties
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CashAndCustomersTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var driver: app.cash.sqldelight.db.SqlDriver
    private lateinit var db: ColmadoDatabase
    private lateinit var admin: String
    private lateinit var area: String
    private lateinit var cash: CashService

    @BeforeTest
    fun setUp() {
        driver = DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()
        db = createDatabase(driver)
        DatabaseSeeder.ensureDefaults(db, device)
        admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        area = OperationsService(db, device).locations().first { it.kind == "SALES_AREA" }.id
        cash = CashService(db, device)
    }

    private fun vm(user: String = admin, database: ColmadoDatabase = db, code: String = device) =
        MostradorViewModel(MostradorStore(database, code, area, "Área"), user)

    private fun MostradorViewModel.sellBeers(n: Int, pay: UiPayment = UiPayment.Efectivo, received: String = "100000") {
        repeat(n) { add(products.first { it.name == "Cerveza lata" }) } // 240 c/u
        payment = pay
        receivedText = received
        charge()
    }

    @Test
    fun sinCajaAbiertaNoSeVende() {
        val vm = vm()
        assertTrue(!vm.cashOpen)
        vm.sellBeers(1)
        assertNull(vm.lastSale)
        vm.openCash("500")
        assertTrue(vm.cashOpen)
        vm.sellBeers(1)
        assertNotNull(vm.lastSale)
        // Una sola caja abierta por área
        assertTrue(cash.open(area, 0, admin).isFailure)
    }

    @Test
    fun arqueoDeLaCaja() {
        val id = cash.open(area, 50_000, admin).getOrThrow() // fondo 500
        val vm = vm()
        vm.sellBeers(2) // 480 en efectivo
        vm.sellBeers(1, UiPayment.Tarjeta) // 240 con tarjeta
        // Devolución de una cerveza de la primera venta: sale 240 de la caja
        val sale = SalesService(db, device).sales(0, Long.MAX_VALUE).last()
        val beer = sale.lines.first().product_id
        assertIs<OperationResult.Done>(ReturnsService(db, device).register(sale.doc.id, listOf(ReturnItem(beer, Qty.ONE, false)), "El cliente se equivocó", null, admin))
        val s = cash.summary(id)!!
        assertEquals(2, s.salesCount)
        assertEquals(48_000, s.cashSalesCents)
        assertEquals(24_000, s.cardCents)
        assertEquals(24_000, s.refundsCents)
        assertEquals(50_000 + 48_000 - 24_000, s.expectedCents)
        val closed = cash.close(id, 73_000, "falta 10", admin).getOrThrow()
        assertEquals(-1_000, closed.differenceCents)
        assertNull(cash.openAt(area))
        assertTrue(cash.close(id, 0, null, admin).isFailure)
    }

    @Test
    fun laAdministradoraVendeEnLaCajaQueAbrioLaVendedora() {
        // La dueña (hub) y el móvil de venta, unido al negocio
        val owner = SyncEngine(driver, db, device).also { it.ensureSelf("Dueña") }
        val sellerCode = "CLM-VENTA"
        owner.registerDevice(sellerCode, "Venta")
        val sellerDriver = DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()
        val sellerDb = createDatabase(sellerDriver).also { DatabaseSeeder.ensureDefaults(it, sellerCode) }
        val sellerSync = SyncEngine(sellerDriver, sellerDb, sellerCode)
        assertTrue(sellerSync.joinBusiness(Changeset.fromJson(owner.exportAll().toJson())).ok)
        fun pull(into: SyncEngine, from: SyncEngine, fromCode: String) =
            assertTrue(into.apply(Changeset.fromJson(from.exportChanges(into.receivedFrom(fromCode)).toJson())).ok)

        // La vendedora abre la caja en su móvil y vende
        val luis = UserService(db, device).createSeller("Luis", "5678", emptySet(), setOf(area))
        pull(sellerSync, owner, device)
        val sellerVm = vm(luis, sellerDb, sellerCode)
        sellerVm.openCash("100")
        sellerVm.sellBeers(1)
        // La caja llega al móvil de la dueña y ella vende en esa misma caja
        pull(owner, sellerSync, sellerCode)
        val ownerVm = vm()
        assertTrue(ownerVm.cashOpen)
        ownerVm.sellBeers(2)
        assertNotNull(ownerVm.lastSale)
        // Su venta vuelve al móvil de venta y cuenta en el arqueo
        pull(sellerSync, owner, device)
        val session = CashService(sellerDb, sellerCode).openAt(area)!!
        val s = CashService(sellerDb, sellerCode).summary(session.id)!!
        assertEquals(3 * 24_000L, s.cashSalesCents)
        assertEquals(2, s.sellers.size)
        assertEquals(10_000 + 72_000L, s.expectedCents)
    }

    @Test
    fun fiadoAbonosYDevolucion() {
        cash.open(area, 0, admin)
        val customers = CustomerService(db, device)
        val vm = vm()
        // Sin cliente no se puede fiar
        repeat(3) { vm.add(vm.products.first { it.name == "Cerveza lata" }) }
        vm.payment = UiPayment.Fiado
        assertTrue(!vm.canCharge)
        assertTrue(vm.addCustomer("María"))
        vm.charge()
        assertEquals("María", vm.lastSale!!.customerName)
        val maria = customers.all().single().id
        assertEquals(72_000, customers.balance(maria)!!.debtCents)

        // Devuelve una cerveza: rebaja la deuda, no sale dinero de la caja
        val sale = SalesService(db, device).sales(0, Long.MAX_VALUE).single()
        val beer = sale.lines.first().product_id
        assertIs<OperationResult.Done>(ReturnsService(db, device).register(sale.doc.id, listOf(ReturnItem(beer, Qty.ONE, false)), "El cliente se equivocó", null, admin))
        assertEquals(48_000, customers.balance(maria)!!.debtCents)

        // Abona 300 en efectivo: entra en la caja; no puede pagar más de lo que debe
        assertTrue(customers.pay(maria, 50_000, PaymentMethod.CASH, area, null, admin).isFailure)
        val abono = customers.pay(maria, 30_000, PaymentMethod.CASH, area, null, admin).getOrThrow()
        assertEquals(18_000, customers.balance(maria)!!.debtCents)
        val s = cash.summary(cash.openAt(area)!!.id)!!
        assertEquals(72_000, s.creditCents)
        assertEquals(24_000, s.creditRefundsCents)
        assertEquals(0, s.refundsCents)
        assertEquals(30_000, s.expectedCents)
        // Anular el abono (administradora) devuelve la deuda
        assertNull(customers.cancelPayment(abono, admin))
        assertEquals(48_000, customers.balance(maria)!!.debtCents)

        // Abono por transferencia: el código del banco y el teléfono son obligatorios
        assertTrue(customers.pay(maria, 1_000, PaymentMethod.TRANSFER, area, null, admin).isFailure)
        assertTrue(customers.pay(maria, 1_000, PaymentMethod.TRANSFER, area, null, admin, transferCode = "EZ998877").isFailure)
        val porTransferencia = customers.pay(maria, 1_000, PaymentMethod.TRANSFER, area, null, admin, transferCode = "ez998877", payerPhone = "53 54445566").getOrThrow()
        val p = db.customersQueries.customerPaymentById(porTransferencia).executeAsOne()
        assertEquals("EZ998877", p.reference)
        assertEquals("54445566", p.payer_phone)
        // Aparece en la caja, una a una, para cuadrarla con el banco
        val turno = cash.summary(cash.openAt(area)!!.id)!!
        val t = turno.transfers.single()
        assertEquals("EZ998877", t.code)
        assertEquals("54445566", t.phone)
        assertEquals(1_000, t.amountCents)
        assertTrue(t.label.startsWith("Abono"))
        // El mismo código no vale dos veces
        assertTrue(customers.pay(maria, 1_000, PaymentMethod.TRANSFER, area, null, admin, transferCode = "EZ998877", payerPhone = "54445566").isFailure)
        assertEquals(47_000, customers.balance(maria)!!.debtCents)
        assertTrue(customers.remove(maria, admin) != null) // aún debe
        assertEquals(4, customers.history(maria).size) // compra, devolución, el abono anulado y el de transferencia
    }

    @Test
    fun migracionDeV6aV7ConservaLosPagos() {
        val v6 = File("src/commonMain/sqldelight/databases/6.db")
        val copy = File.createTempFile("colmado-v6", ".db").also { v6.copyTo(it, overwrite = true); it.deleteOnExit() }
        val d = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        d.execute(null, "INSERT INTO app_user(id, name, role, pin_hash, pin_salt, active, created_at, updated_at, deleted_at, origin_device) VALUES ('u','Ana','ADMIN','h','s',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO location VALUES ('a','Área','SALES_AREA',1,1,1,NULL,'dev')", 0)
        d.execute(null, "INSERT INTO document(id, type, number, status, location_from_id, user_id, created_at, updated_at, origin_device) VALUES ('d','SALE',1,'CONFIRMED','a','u',1,1,'dev')", 0)
        d.execute(null, "INSERT INTO payment(id, document_id, method, amount_cents, created_at, origin_device) VALUES ('p','d','CASH',500,1,'dev')", 0)
        ColmadoDatabase.Schema.migrate(d, 6, ColmadoDatabase.Schema.version).value
        val migrated = createDatabase(d)
        assertEquals(500, migrated.documentsQueries.paymentsOf("d").executeAsOne().amount_cents)
        // Ya admite el fiado
        d.execute(null, "INSERT INTO payment(id, document_id, method, amount_cents, created_at, origin_device) VALUES ('p2','d','CREDIT',100,1,'dev')", 0)
        assertEquals(2, migrated.documentsQueries.paymentsOf("d").executeAsList().size)
        d.close()
    }
}

class ClosingStockTest {
    @Test
    fun alCerrarSeGuardaLoQueQuedoEnElMostrador() {
        val device = "CLM-TEST-0000-0000-0000"
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        val ops = OperationsService(db, device)
        val area = ops.locations().first { it.kind == "SALES_AREA" }.id
        val cash = CashService(db, device)
        val id = cash.open(area, 0, admin).getOrThrow()
        val vm = MostradorViewModel(MostradorStore(db, device, area, "Área"), admin)
        repeat(2) { vm.onBarcode("7501000002") } // 2 aguas de 30
        vm.receivedText = "300"; vm.charge()
        // Con la caja abierta se ve lo de ahora
        val agua = cash.summary(id)!!.remaining.first { it.name == "Agua natural 1 L" }
        assertEquals(Qty.units(28), agua.qtyMilli)
        assertTrue(cash.summary(id)!!.remaining.any { it.name == "Malta lata" && it.qtyMilli <= 0 }) // agotado
        cash.close(id, 30_000, null, admin).getOrThrow()
        // Después entra más agua al área: el cierre sigue mostrando lo que quedó ese día
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        ops.post(com.example.colmado.data.DocumentType.ISSUE, admin, listOf(com.example.colmado.data.OperationLine(agua.productId, Qty.units(10))), fromLocationId = central, toLocationId = area)
        assertEquals(Qty.units(38), ops.stockOf(agua.productId, area))
        val closed = cash.summary(id)!!
        assertEquals(Qty.units(28), closed.remaining.first { it.productId == agua.productId }.qtyMilli)
        assertTrue(closed.remainingValueCents > 0)
        // La foto del cierre viaja con la caja a los otros móviles
        val owner = SyncEngine(db, device).also { it.ensureSelf("Dueña") }
        owner.registerDevice("CLM-OTRO", "Otro")
        val other = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create()).also { DatabaseSeeder.ensureDefaults(it, "CLM-OTRO") }
        assertTrue(SyncEngine(other, "CLM-OTRO").joinBusiness(Changeset.fromJson(owner.exportAll().toJson())).ok)
        assertEquals(Qty.units(28), CashService(other, "CLM-OTRO").summary(id)!!.remaining.first { it.productId == agua.productId }.qtyMilli)
    }

    @Test
    fun migracionDeV8aV9() {
        val v8 = File("src/commonMain/sqldelight/databases/8.db")
        val copy = File.createTempFile("colmado-v8", ".db").also { v8.copyTo(it, overwrite = true); it.deleteOnExit() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        ColmadoDatabase.Schema.migrate(driver, 8, 9).value
        driver.executeQuery(null, "SELECT closing_stock FROM cash_session LIMIT 1", { app.cash.sqldelight.db.QueryResult.Unit }, 0)
        driver.close()
    }
}
