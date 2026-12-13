package com.example.colmado

import com.example.colmado.data.BusinessSettings
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.OperationsService
import com.example.colmado.data.Qty
import com.example.colmado.data.ProductService
import com.example.colmado.data.DocumentType
import com.example.colmado.data.OperationLine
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
import kotlin.test.assertFalse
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
        assertEquals(24_000, refresco.stockMilli)
        assertEquals(35_000, refresco.priceCents)
        assertTrue(vm.products.none { it.name == "Malta lata" }) // nunca llegó al área: no aparece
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
        assertEquals(21_000, vm.products.first { it.id == refresco.id }.stockMilli) // el catálogo se recarga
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
        // El código del banco y el teléfono son opcionales; si se escriben, deben ser válidos
        assertTrue(vm.needsTransferProof)
        assertTrue(vm.canCharge)
        vm.transferCodeText = "tm 12345678"
        vm.transferPhoneText = "1234"
        assertFalse(vm.canCharge) // teléfono no válido
        vm.transferPhoneText = "+53 5212 3456"
        assertTrue(vm.canCharge)
        vm.charge()
        val sale = assertNotNull(vm.lastSale)
        assertEquals(2_000, sale.surchargeCents)
        assertEquals("TM12345678", sale.transferCode)
        assertEquals("52123456", sale.transferPhone)
        val doc = db.documentsQueries.documentsOfTypes(listOf("SALE"), 1).executeAsOne()
        assertEquals(22_000, doc.total_cents)
        assertEquals(2_000, doc.surcharge_cents)
        val pay = db.documentsQueries.paymentsOf(doc.id).executeAsOne()
        assertEquals("TM12345678", pay.reference)
        assertEquals("52123456", pay.payer_phone)
        assertTrue(vm.transferCodeText.isEmpty()) // listo para la próxima venta

        // El mismo código no se puede cobrar dos veces
        repeat(2) { vm.add(pan) }
        vm.payment = PaymentMethod.Transferencia
        vm.transferCodeText = "TM12345678"
        vm.transferPhoneText = "52123456"
        vm.charge()
        assertTrue(vm.message?.contains("ya se cobró") == true, vm.message)
        assertEquals(1, db.documentsQueries.documentsOfTypes(listOf("SALE"), 10).executeAsList().size)
    }

    @Test
    fun mixtoPideLosDatosSoloSiHayParteEnTransferencia() {
        val pan = vm.products.first { it.name == "Pan de agua" }
        repeat(4) { vm.add(pan) } // 200
        vm.payment = PaymentMethod.Mixto
        vm.receivedText = "200"
        assertFalse(vm.needsTransferProof) // todo en efectivo
        vm.receivedText = "100"
        assertTrue(vm.needsTransferProof)
        assertTrue(vm.canCharge) // los datos de la transferencia son opcionales
    }

    @Test
    fun mixtoMuestraLoQueSePagaPorTransferencia() {
        val pan = vm.products.first { it.name == "Pan de agua" }
        repeat(4) { vm.add(pan) } // 200
        vm.payment = PaymentMethod.Mixto
        // Sin escribir aún el efectivo, todo va por transferencia
        assertEquals(20_000 + vm.surcharge, vm.transferAmount)
        vm.receivedText = "150"
        assertEquals(5_000 + vm.surcharge, vm.transferAmount)
        assertFalse(vm.cashExceeds)
        vm.receivedText = "250"
        assertTrue(vm.cashExceeds)
        assertFalse(vm.canCharge)
        vm.payment = PaymentMethod.Efectivo
        assertEquals(0, vm.transferAmount)
    }

    @Test
    fun noSeVendeMasDeLoQueHay() {
        val frijoles = vm.products.first { it.name == "Frijoles negros" } // 4 en el área
        repeat(6) { vm.add(frijoles) }
        assertEquals(4_000, vm.cart.single().qtyMilli)
        assertNotNull(vm.message)
        // La malta llega al área y se agota: aparece como agotada y no se puede vender
        val maltaId = ProductService(db, device).all().first { it.name == "Malta lata" }.id
        val central = ops.locations().first { it.kind == "CENTRAL" }.id
        ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(maltaId, Qty.units(1))), fromLocationId = central, toLocationId = area)
        ops.post(DocumentType.INTERNAL_USE, admin, listOf(OperationLine(maltaId, Qty.units(1))), fromLocationId = area)
        vm.reload()
        val malta = vm.products.first { it.name == "Malta lata" }
        assertTrue(malta.soldOut)
        vm.message = null
        vm.add(malta)
        assertNull(vm.cart.firstOrNull { it.product.id == malta.id })
    }
}
