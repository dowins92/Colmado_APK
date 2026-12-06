package com.example.colmado

import com.example.colmado.data.BusinessSettings
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.PaymentMethod
import com.example.colmado.data.Qty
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
import com.example.colmado.ui.ventas.mostrador.PaymentMethod as UiPayment
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SalesTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var sales: SalesService
    private lateinit var ops: OperationsService
    private lateinit var admin: String
    private lateinit var seller: String
    private lateinit var area: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val users = UserService(db, device)
        admin = users.createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        ops = OperationsService(db, device)
        area = ops.locations().first { it.kind == "SALES_AREA" }.id
        seller = users.createSeller("Luis", "5678", setOf(SellerPermission.SUSPEND_SALE), setOf(area))
        sales = SalesService(db, device)
        BusinessSettings(db, device).setTransferSurchargeBp(1_000, admin)
    }

    /** Vende con el Mostrador real: [items] = nombre → unidades. */
    private var codes = 0

    private fun sell(user: String, payment: UiPayment, vararg items: Pair<String, Int>) {
        com.example.colmado.data.CashService(db, device).open(area, 0, user)
        val vm = MostradorViewModel(MostradorStore(db, device, area, "Área de venta 1"), user)
        items.forEach { (name, n) -> val p = vm.products.first { it.name == name }; repeat(n) { vm.add(p) } }
        vm.payment = payment
        if (payment == UiPayment.Efectivo) vm.receivedText = (vm.total / 100 + 1).toString()
        if (payment == UiPayment.Transferencia) { vm.transferCodeText = "TM" + nowMillis() + (codes++); vm.transferPhoneText = "52123456" }
        vm.charge()
        assertTrue(vm.lastSale != null, vm.message)
    }

    private fun today() = sales.sales(localDayStart(nowMillis()), localDayStart(nowMillis(), 1))

    @Test
    fun resumenDelDiaPorFormaDePago() {
        sell(seller, UiPayment.Efectivo, "Agua natural 1 L" to 2) // 300
        sell(seller, UiPayment.Transferencia, "Pan de agua" to 4) // 200 + 20 de recargo
        sell(admin, UiPayment.Tarjeta, "Cerveza lata" to 1) // 240
        val list = today()
        assertEquals(3, list.size)
        val s = sales.summary(list)
        assertEquals(3, s.count)
        assertEquals(30_000 + 22_000 + 24_000, s.totalCents)
        assertEquals(30_000, s.byMethod[PaymentMethod.CASH])
        assertEquals(22_000, s.byMethod[PaymentMethod.TRANSFER])
        assertEquals(24_000, s.byMethod[PaymentMethod.CARD])
        assertEquals(2_000, s.surchargeCents)
        assertEquals(25_333, s.averageCents)
        assertEquals("Agua natural 1 L", sales.topProducts(list).first().name)
        assertEquals("Luis", list.last().seller) // la primera venta del día (orden más reciente primero)
    }

    @Test
    fun soloElAdministradorAnulaYVuelvenLasExistencias() {
        sell(seller, UiPayment.Efectivo, "Cerveza lata" to 3)
        val sale = today().single()
        val before = ops.stockOf(sale.lines.single().product_id, area)
        assertIs<OperationResult.Failed>(sales.cancel(sale.doc.id, seller, "Error"))
        assertIs<OperationResult.Done>(sales.cancel(sale.doc.id, admin, "Cliente devolvió"))
        assertEquals(before + Qty.units(3), ops.stockOf(sale.lines.single().product_id, area))
        val s = sales.summary(today())
        assertEquals(0, s.count)
        assertEquals(1, s.cancelledCount)
        assertTrue(sales.sale(sale.doc.id)!!.cancelled)
    }

    @Test
    fun historialPorPeriodoYAreaYComprobante() {
        sell(seller, UiPayment.Efectivo, "Arroz" to 2)
        val now = nowMillis()
        assertEquals(1, sales.sales(localDayStart(now, -6), localDayStart(now, 1), area).size)
        assertEquals(0, sales.sales(localDayStart(now, -1), localDayStart(now)).size) // ayer: nada
        assertEquals(0, sales.sales(0, Long.MAX_VALUE, "otra-area").size)
        val sale = today().single()
        val text = sales.receiptText(sale, "Colmado Prueba") { "05/12/2026 10:00" }
        assertTrue("Comprobante ${sale.number}" in text)
        assertTrue("Arroz" in text && "TOTAL: \$560.00" in text, text)
    }
}
