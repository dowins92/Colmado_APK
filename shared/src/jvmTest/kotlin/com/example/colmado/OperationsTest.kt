package com.example.colmado

import com.example.colmado.data.CostingMethod
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductArtKey
import com.example.colmado.data.ProductInput
import com.example.colmado.data.ProductService
import com.example.colmado.data.Qty
import com.example.colmado.data.Quantities
import com.example.colmado.data.SampleData
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OperationsTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var ops: OperationsService
    private lateinit var products: ProductService
    private lateinit var admin: String
    private lateinit var central: String
    private lateinit var area: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        admin = UserService(db, device).createAdmin("Ana", "1234")
        ops = OperationsService(db, device)
        products = ProductService(db, device)
        central = ops.locations().first { it.kind == "CENTRAL" }.id
        area = ops.locations().first { it.kind == "SALES_AREA" }.id
    }

    private fun product(name: String, cost: Long = 0, barcode: String? = null): String =
        products.create(
            ProductInput(name, null, ops.warehouse.units().first { it.name == "Unidad" }.id, barcode, cost, 1_000, 0, false, ProductArtKey.encode("Bag", "43A047")),
            admin,
        ).getOrThrow()

    @Test
    fun losProductosDeEjemploEntranYSurtenElArea() {
        val summary = SampleData.load(db, device, admin)
        assertTrue(summary.isSuccess, summary.exceptionOrNull()?.message)
        assertEquals(SampleData.count, products.all().size)
        val refresco = products.all().first { it.name.startsWith("Refresco") }
        assertEquals(Qty.units(24), ops.stockOf(refresco.id, central)) // 48 recibidos − 24 al área
        assertEquals(Qty.units(24), ops.stockOf(refresco.id, area))
        assertEquals("Bottle" to "D32F2F", ProductArtKey.decode(refresco.image_path))
        assertEquals(2, ops.documents(com.example.colmado.data.OperationKind.Entradas).size + ops.documents(com.example.colmado.data.OperationKind.Salidas).size)
        assertTrue(SampleData.load(db, device, admin).isFailure) // no se duplican
    }

    @Test
    fun elCostoPromedioSeActualizaAlRecibir() {
        val arroz = product("Arroz", cost = 0)
        ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(arroz, Qty.units(10), 2_000)), toLocationId = central)
        assertEquals(2_000, products.byId(arroz)!!.cost_cents)
        ops.post(DocumentType.PURCHASE, admin, listOf(OperationLine(arroz, Qty.units(10), 3_000)), toLocationId = central)
        assertEquals(2_500, products.byId(arroz)!!.cost_cents) // (10×20 + 10×30) / 20
        ops.warehouse.setCostingMethod(CostingMethod.LAST, admin)
        ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(arroz, Qty.units(1), 4_000)), toLocationId = central)
        assertEquals(4_000, products.byId(arroz)!!.cost_cents)
    }

    @Test
    fun noSeSacaMasDeLoQueHayYLaMermaPideMotivo() {
        val leche = product("Leche")
        ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(leche, Qty.units(5), 300)), toLocationId = central)
        val r = ops.post(DocumentType.ISSUE, admin, listOf(OperationLine(leche, Qty.units(8))), fromLocationId = central, toLocationId = area)
        assertIs<OperationResult.Failed>(r)
        assertTrue("«Leche»" in r.message && "hay 5" in r.message, r.message)
        assertIs<OperationResult.Failed>(ops.post(DocumentType.SHRINKAGE, admin, listOf(OperationLine(leche, Qty.units(1))), fromLocationId = central))
        val merma = ops.warehouse.reasons().first { it.name == "Merma" }.id
        assertIs<OperationResult.Done>(ops.post(DocumentType.SHRINKAGE, admin, listOf(OperationLine(leche, Qty.units(1))), fromLocationId = central, reasonId = merma))
        assertEquals(Qty.units(4), ops.stockOf(leche, central))
    }

    @Test
    fun transferenciaPendienteHastaConfirmarLaRecepcion() {
        val pan = product("Pan")
        ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(pan, Qty.units(20), 50)), toLocationId = central)
        ops.warehouse.setTransferRequiresConfirmation(true, admin)
        val t = ops.post(DocumentType.TRANSFER, admin, listOf(OperationLine(pan, Qty.units(8))), fromLocationId = central, toLocationId = area)
        assertIs<OperationResult.Done>(t)
        assertTrue(t.pending)
        assertEquals(Qty.units(20), ops.stockOf(pan, central)) // aún no se mueve nada
        assertEquals(1, ops.pendingTransfers().size)
        assertIs<OperationResult.Done>(ops.confirmReception(t.documentId, admin))
        assertEquals(Qty.units(12), ops.stockOf(pan, central))
        assertEquals(Qty.units(8), ops.stockOf(pan, area))
        assertTrue(ops.pendingTransfers().isEmpty())
        assertIs<OperationResult.Failed>(ops.confirmReception(t.documentId, admin)) // no se confirma dos veces
    }

    @Test
    fun anularDevuelveLasExistenciasYDescartarUnaPendiente() {
        val cafe = product("Café")
        val entry = ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(cafe, Qty.units(6), 700)), toLocationId = central) as OperationResult.Done
        assertIs<OperationResult.Done>(ops.cancel(entry.documentId, admin, "Error al registrar"))
        assertEquals(0, ops.stockOf(cafe, central))
        assertEquals("CANCELLED", ops.document(entry.documentId)!!.status)

        ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(cafe, Qty.units(6), 700)), toLocationId = central)
        ops.warehouse.setTransferRequiresConfirmation(true, admin)
        val t = ops.post(DocumentType.TRANSFER, admin, listOf(OperationLine(cafe, Qty.units(2))), fromLocationId = central, toLocationId = area) as OperationResult.Done
        assertIs<OperationResult.Done>(ops.cancel(t.documentId, admin, "No se envió"))
        assertEquals(Qty.units(6), ops.stockOf(cafe, central))
    }

    @Test
    fun numeracionConElNumeroDelDispositivo() {
        val sal = product("Sal")
        val first = ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(sal, Qty.units(1), 10)), toLocationId = central) as OperationResult.Done
        assertEquals("ENT-0001", first.number) // sin enlazar todavía
        SyncEngine(db, device).ensureSelf("Móvil principal")
        assertEquals("ENT-01-0001", ops.number(ops.document(first.documentId)!!))
    }

    @Test
    fun productosConCodigoUnicoYCantidades() {
        product("Galletas", barcode = "123")
        assertTrue(products.create(ProductInput("Otra", null, ops.warehouse.units().first().id, "123", 0, 0, 0, false, null), admin).isFailure)
        assertEquals("2,5", Quantities.format(2_500))
        assertEquals(2_500, Quantities.parse("2,5"))
        assertEquals(null, Quantities.parse("2,5", decimals = false))
        assertNotNull(Quantities.parse("3", decimals = false))
    }
}
