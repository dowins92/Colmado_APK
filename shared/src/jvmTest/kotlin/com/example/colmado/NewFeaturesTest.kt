package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.AlertsService
import com.example.colmado.data.CashService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentType
import com.example.colmado.data.EscPos
import com.example.colmado.data.IsoDates
import com.example.colmado.data.OperationLine
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductService
import com.example.colmado.data.Qty
import com.example.colmado.data.Receipt
import com.example.colmado.data.SalesService
import com.example.colmado.data.SampleData
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.data.expiring
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.ui.ventas.mostrador.MostradorStore
import com.example.colmado.ui.ventas.mostrador.MostradorViewModel
import java.io.File
import java.time.LocalDate
import java.util.Properties
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lector de códigos, comprobantes impresos y vencimientos. */
class NewFeaturesTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var admin: String
    private lateinit var ops: OperationsService
    private lateinit var central: String
    private lateinit var area: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        ops = OperationsService(db, device)
        central = ops.locations().first { it.kind == "CENTRAL" }.id
        area = ops.locations().first { it.kind == "SALES_AREA" }.id
    }

    private fun product(name: String) = ProductService(db, device).all().first { it.name == name }.id

    @Test
    fun elCodigoLeidoConLaCamaraVaAlCarrito() {
        CashService(db, device).open(area, 0, admin)
        val vm = MostradorViewModel(MostradorStore(db, device, area, "Área"), admin)
        assertTrue(vm.onBarcode("7501000002")) // agua: sigue escaneando
        assertTrue(vm.onBarcode("7501000002"))
        assertEquals(2_000, vm.cart.single().qtyMilli)
        assertTrue(!vm.onBarcode("0000000000")) // desconocido: se para y avisa
        assertTrue(vm.message!!.contains("0000000000"))
    }

    @Test
    fun comprobanteParaImpresoraTermica() {
        CashService(db, device).open(area, 0, admin)
        val vm = MostradorViewModel(MostradorStore(db, device, area, "Área"), admin)
        vm.onBarcode("7501000002")
        vm.receivedText = "200"
        vm.charge()
        val sale = SalesService(db, device).sales(0, Long.MAX_VALUE).single()
        val receipt = Receipt.of(sale, "Colmado Ñico", { "05/12/2026 17:30" })
        val lines = EscPos.lines(receipt)
        assertTrue(lines.all { it.length <= EscPos.WIDTH }, lines.joinToString("\n"))
        assertTrue(lines.any { it.startsWith("TOTAL") && it.endsWith("$150.00") })
        assertTrue(lines.any { it.startsWith("Agua natural 1 L") })
        assertEquals("Atendio: Ana", lines.first { it.startsWith("Atend") }) // sin tildes para la impresora
        val bytes = EscPos.bytes(receipt)
        assertEquals(0x1B, bytes[0].toInt()); assertEquals(0x40, bytes[1].toInt()) // ESC @
        assertTrue(bytes.decodeToString().contains("Colmado Nico"))
        assertEquals(EscPos.WIDTH, EscPos.twoColumns("Un nombre de producto muy, muy largo", "$1,000.00").length)
    }

    @Test
    fun fechas() {
        assertEquals("2026-12-31", IsoDates.fromDayMonthYear("31/12/2026"))
        assertEquals("2027-01-05", IsoDates.fromDayMonthYear("5/1/27"))
        assertNull(IsoDates.fromDayMonthYear("31/13/2026"))
        assertEquals(1L, IsoDates.epochDay("2027-01-01")!! - IsoDates.epochDay("2026-12-31")!!)
        assertEquals(LocalDate.parse("2026-12-05").toEpochDay(), IsoDates.epochDay("2026-12-05"))
        assertEquals("31/12/2026", IsoDates.toDayMonthYear("2026-12-31"))
    }

    @Test
    fun lotesProximosAVencer() {
        val today = LocalDate.now()
        val arroz = product("Arroz") // 100 lb sin fecha (60 en el almacén y 40 en el área)
        fun receive(qty: Int, expires: LocalDate) = assertIs<OperationResult.Done>(
            ops.post(DocumentType.RECEIPT, admin, listOf(OperationLine(arroz, Qty.units(qty), 21_000, expires.toString())), toLocationId = central),
        )
        receive(20, today.plusDays(10))
        receive(30, today.plusDays(200))
        val alerts = AlertsService(db, device)
        // Quedan 150: el lote más nuevo (30, lejos) y el de 20 (vence en 10 días) siguen enteros
        val first = alerts.expiring(today.toString()).single()
        assertEquals(10, first.daysLeft)
        assertEquals(Qty.units(20), first.qtyMilli)
        // Se dan de baja 110 del almacén: quedan 40 → 30 del lote nuevo y 10 del que vence pronto
        val merma = ops.warehouse.reasons().first { it.name == "Merma" }.id
        ops.post(DocumentType.SHRINKAGE, admin, listOf(OperationLine(arroz, Qty.units(110))), fromLocationId = central, reasonId = merma)
        assertEquals(Qty.units(10), alerts.expiring(today.toString()).single().qtyMilli)
        // Dentro de 11 días ya está vencido
        assertTrue(alerts.expiring(today.plusDays(11).toString()).single().expired)
    }

    @Test
    fun migracionDeV7aV8() {
        val v7 = File("src/commonMain/sqldelight/databases/7.db")
        val copy = File.createTempFile("colmado-v7", ".db").also { v7.copyTo(it, overwrite = true); it.deleteOnExit() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        ColmadoDatabase.Schema.migrate(driver, 7, 8).value
        driver.executeQuery(null, "SELECT expires_on FROM document_line LIMIT 1", { app.cash.sqldelight.db.QueryResult.Unit }, 0)
        driver.close()
    }
}
