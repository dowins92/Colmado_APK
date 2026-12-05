package com.example.colmado

import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.Qty
import com.example.colmado.data.ReturnItem
import com.example.colmado.data.ReturnReasons
import com.example.colmado.data.ReturnsService
import com.example.colmado.data.SalesService
import com.example.colmado.data.SampleData
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.localDayStart
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ReturnsTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var returns: ReturnsService
    private lateinit var ops: OperationsService
    private lateinit var users: UserService
    private lateinit var admin: String
    private lateinit var seller: String
    private lateinit var area: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        users = UserService(db, device)
        admin = users.createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        ops = OperationsService(db, device)
        area = ops.locations().first { it.kind == "SALES_AREA" }.id
        seller = users.createSeller("Luis", "5678", emptySet(), setOf(area))
        returns = ReturnsService(db, device)
    }

    /** Venta real: 4 cervezas (240 c/u) y 2 aguas (150 c/u) = 1260, con [discountPct] de descuento. */
    private fun sell(discountPct: Int = 0): String {
        com.example.colmado.data.CashService(db, device).open(area, 0, admin)
        val vm = MostradorViewModel(MostradorStore(db, device, area, "Área de venta 1"), admin)
        repeat(4) { vm.add(vm.products.first { it.name == "Cerveza lata" }) }
        repeat(2) { vm.add(vm.products.first { it.name == "Agua natural 1 L" }) }
        vm.discountPct = discountPct
        vm.receivedText = "2000"
        vm.charge()
        return SalesService(db, device).sales(localDayStart(nowMillis()), localDayStart(nowMillis(), 1)).first().doc.id
    }

    private fun product(name: String) = ops.locations().let { db.catalogQueries.productsFull().executeAsList().first { it.name == name }.id }

    @Test
    fun devolverParteDeUnaVentaVuelveALasExistenciasYReembolsa() {
        val sale = sell()
        val cerveza = product("Cerveza lata")
        val before = ops.stockOf(cerveza, area)
        val r = returns.register(sale, listOf(ReturnItem(cerveza, Qty.units(2))), ReturnReasons.all[2], null, admin)
        assertIs<OperationResult.Done>(r)
        assertEquals("DEV-0001", r.number)
        assertEquals(before + Qty.units(2), ops.stockOf(cerveza, area))
        val doc = ops.document(r.documentId)!!
        assertEquals(48_000, doc.total_cents) // 2 × 240
        assertEquals(sale, doc.related_document_id)
        // Ya no se pueden devolver más de las 2 que quedan
        assertEquals(Qty.units(2), returns.returnable(sale).first { it.productId == cerveza }.availableMilli)
        assertIs<OperationResult.Failed>(returns.register(sale, listOf(ReturnItem(cerveza, Qty.units(3))), "Otro", null, admin))
    }

    @Test
    fun elReembolsoDescuentaElDescuentoProporcional() {
        val sale = sell(discountPct = 10) // 1260 − 126
        val agua = product("Agua natural 1 L")
        val r = returns.register(sale, listOf(ReturnItem(agua, Qty.units(2))), "Otro", null, admin) as OperationResult.Done
        assertEquals(30_000 - 3_000, ops.document(r.documentId)!!.total_cents) // 300 − 10 %
    }

    @Test
    fun loDanadoNoVuelveALaVentaYQuedaComoMerma() {
        val sale = sell()
        val cerveza = product("Cerveza lata")
        val before = ops.stockOf(cerveza, area)
        val r = returns.register(sale, listOf(ReturnItem(cerveza, Qty.units(1), damaged = true)), ReturnReasons.all[0], null, admin)
        assertIs<OperationResult.Done>(r)
        assertEquals(before, ops.stockOf(cerveza, area)) // entra y sale
        val merma = db.documentsQueries.documentsOfTypes(listOf("SHRINKAGE"), 5).executeAsList().single()
        assertEquals(r.documentId, merma.related_document_id)
    }

    @Test
    fun elVendedorNecesitaElPermiso() {
        val sale = sell()
        val agua = product("Agua natural 1 L")
        assertFalse(returns.canRegister(seller))
        assertIs<OperationResult.Failed>(returns.register(sale, listOf(ReturnItem(agua, Qty.units(1))), "Otro", null, seller))
        users.setPermissions(seller, setOf(SellerPermission.RETURNS), admin)
        assertTrue(returns.canRegister(seller))
        assertIs<OperationResult.Done>(returns.register(sale, listOf(ReturnItem(agua, Qty.units(1))), "Otro", null, seller))
        val today = returns.returns(localDayStart(nowMillis()), localDayStart(nowMillis(), 1), area)
        assertEquals(1, today.size)
        assertEquals("VEN-0001", today.single().saleNumber)
    }
}
