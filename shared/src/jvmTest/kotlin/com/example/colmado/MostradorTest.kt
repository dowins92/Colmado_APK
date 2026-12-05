package com.example.colmado

import com.example.colmado.data.BusinessSettings
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.OperationsService
import com.example.colmado.data.Qty
import com.example.colmado.data.SampleData
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import com.example.colmado.ui.ventas.mostrador.PaymentMethod
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** El Mostrador vende los productos reales del área y registra cada venta en la base de datos. */
class MostradorTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var ops: OperationsService
    private lateinit var admin: String
    private lateinit var area: String
    private lateinit var vm: MostradorViewModel

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        ops = OperationsService(db, device)
        val location = ops.locations().first { it.kind == "SALES_AREA" }
        area = location.id
        com.example.colmado.data.CashService(db, device).open(area, 0, admin)
        vm = MostradorViewModel(MostradorStore(db, device, area, location.name), admin)
    }

    @Test
    fun elCatalogoSaleDeLaBaseConLasExistenciasDelArea() {
        val refresco = vm.products.first { it.name.startsWith("Refresco") }
        assertEquals(24, refresco.stock)
        assertEquals(35_000, refresco.priceCents)
        assertTrue(vm.products.first { it.name == "Malta lata" }.soldOut) // no se envió al área
        assertTrue(vm.categories.any { it.second == "Bebidas" })
    }

    @Test
    fun ventaEnEfectivoDescuentaExistenciasYNumera() {
        val refresco = vm.products.first { it.name.startsWith("Refresco") }
        repeat(3) { vm.add(refresco) }
        vm.receivedText = "2000"
        vm.charge()
        val sale = assertNotNull(vm.lastSale)
        assertEquals("VEN-0001", sale.number)
        assertEquals(105_000, sale.totalCents)
        assertEquals(95_000, sale.changeCents)
        assertEquals(Qty.units(21), ops.stockOf(refresco.id, area))
        assertEquals(21, vm.products.first { it.id == refresco.id }.stock) // el catálogo se recarga
        assertTrue(vm.cart.isEmpty())
    }

    @Test
    fun transferenciaConRecargoQuePagaElCliente() {
        BusinessSettings(db, device).setTransferSurchargeBp(1_000, admin) // 10 %
        val pan = vm.products.first { it.name == "Pan de agua" }
        repeat(4) { vm.add(pan) } // 4 × 50 = 200
        vm.payment = PaymentMethod.Transferencia
        assertEquals(2_000, vm.surcharge)
        assertEquals(22_000, vm.total)
        vm.charge()
        val sale = assertNotNull(vm.lastSale)
        assertEquals(2_000, sale.surchargeCents)
        val doc = db.documentsQueries.documentsOfTypes(listOf("SALE"), 1).executeAsOne()
        assertEquals(22_000, doc.total_cents)
        assertEquals(2_000, doc.surcharge_cents)
    }

    @Test
    fun noSeVendeMasDeLoQueHay() {
        val frijoles = vm.products.first { it.name == "Frijoles negros" } // 4 en el área
        repeat(6) { vm.add(frijoles) }
        assertEquals(4, vm.cart.single().qty)
        assertNotNull(vm.message)
        val malta = vm.products.first { it.name == "Malta lata" }
        vm.message = null
        vm.add(malta)
        assertNull(vm.cart.firstOrNull { it.product.id == malta.id })
    }
}
