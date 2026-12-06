package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.BusinessSettings
import com.example.colmado.data.CurrencyService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentInput
import com.example.colmado.data.DocumentType
import com.example.colmado.data.InventoryService
import com.example.colmado.data.LineInput
import com.example.colmado.data.LocationService
import com.example.colmado.data.PaymentInput
import com.example.colmado.data.PaymentMethod
import com.example.colmado.data.Percent
import com.example.colmado.data.PostResult
import com.example.colmado.data.Qty
import com.example.colmado.data.Rates
import com.example.colmado.data.SellerPermission
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.data.newId
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdminTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var users: UserService
    private lateinit var currencies: CurrencyService
    private lateinit var settings: BusinessSettings
    private lateinit var admin: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        users = UserService(db, device)
        currencies = CurrencyService(db, device)
        settings = BusinessSettings(db, device)
        admin = users.createAdmin("Ana", "1234")
    }

    @Test
    fun monedaBaseYTasas() {
        assertEquals("CUP", currencies.base()?.code)
        assertNotNull(currencies.add("US", "Dólar", "US$", admin)) // código inválido: devuelve error
        assertNull(currencies.add("usd", "Dólar", "US$", admin))
        assertNotNull(currencies.add("USD", "Otro", "$", admin)) // repetida
        assertNull(currencies.currentRate("USD")) // sin tasa todavía
        assertNull(currencies.setRate("USD", Rates.parse("320")!!, admin))
        assertNull(currencies.setRate("USD", Rates.parse("335,5")!!, admin))
        assertEquals(335_500_000, currencies.currentRate("USD"))
        assertEquals(2, currencies.history("USD").size) // se conserva el historial
        // 10 USD → 3355 CUP; 1000 CUP → 2,98 USD (redondeo hacia arriba)
        assertEquals(335_500, currencies.toBase(1_000, "USD"))
        assertEquals(299, currencies.fromBase(100_000, "USD"))
        assertNotNull(currencies.setRate("CUP", 2_000_000, admin)) // la base siempre vale 1
    }

    @Test
    fun formatosDeTasaYPorcentaje() {
        assertEquals(320_000_000, Rates.parse("320"))
        assertEquals(320_500_000, Rates.parse("320.5"))
        assertNull(Rates.parse("abc"))
        assertEquals("335,5", Rates.format(335_500_000))
        assertEquals(1000, Percent.parse("10"))
        assertEquals(250, Percent.parse("2,5 %"))
        assertNull(Percent.parse("10,555"))
        assertEquals("2,5 %", Percent.format(250))
    }

    @Test
    fun recargoPorTransferenciaLoPagaElCliente() {
        assertEquals(0, settings.transferSurcharge(10_000))
        assertNull(settings.setTransferSurchargeBp(1000, admin)) // 10 %
        assertEquals(1_000, settings.transferSurcharge(10_000))
        assertNotNull(settings.setTransferSurchargeBp(20_000, admin))

        // La venta registra el recargo y el total lo incluye
        val area = db.locationsQueries.selectByKind("SALES_AREA").executeAsOne().id
        val unit = db.catalogQueries.selectUnits().executeAsList().first().id
        val product = newId()
        db.catalogQueries.insertProduct(product, "Aceite", null, unit, null, 0, 5_000, 0, null, 0, null, 1, 1, device)
        val inventory = InventoryService(db, device)
        inventory.post(DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(product, Qty.units(5))), toLocationId = area))
        val surcharge = settings.transferSurcharge(10_000)
        val sale = inventory.post(
            DocumentInput(
                DocumentType.SALE, admin, listOf(LineInput(product, Qty.units(2), unitPriceCents = 5_000)), fromLocationId = area,
                payments = listOf(PaymentInput(PaymentMethod.TRANSFER, 10_000, surchargeCents = surcharge, reference = "TM0001", payerPhone = "52123456")),
            )
        )
        assertIs<PostResult.Posted>(sale)
        val doc = db.documentsQueries.selectDocument(sale.documentId).executeAsOne()
        assertEquals(1_000, doc.surcharge_cents)
        assertEquals(11_000, doc.total_cents)
        assertEquals(1_000, db.documentsQueries.paymentsOf(sale.documentId).executeAsOne().surcharge_cents)
    }

    @Test
    fun gestionDeVendedores() {
        val locations = LocationService(db, device)
        assertNull(locations.add("Área de venta 2", "SALES_AREA", admin))
        assertNotNull(locations.add("área de venta 2", "SALES_AREA", admin)) // repetida
        val areas = db.locationsQueries.selectByKind("SALES_AREA").executeAsList().map { it.id }.toSet()

        val luis = users.createSeller("Luis", "5678")
        users.setPermissions(luis, setOf(SellerPermission.SUSPEND_SALE, SellerPermission.FOREIGN_CURRENCY), admin)
        users.setLocations(luis, areas, admin)
        assertEquals(setOf(SellerPermission.SUSPEND_SALE, SellerPermission.FOREIGN_CURRENCY), users.permissionNamesOf(luis))
        assertEquals(areas, users.locationIdsOf(luis))

        users.setPermissions(luis, setOf(SellerPermission.SUSPEND_SALE), admin)
        assertEquals(setOf(SellerPermission.SUSPEND_SALE), users.permissionNamesOf(luis))

        assertNull(users.resetPin(luis, "4321", admin))
        assertNull(users.login(luis, "5678"))
        assertNotNull(users.login(luis, "4321"))

        users.setActive(luis, false, admin)
        assertNull(users.login(luis, "4321")) // desactivado no entra
        assertTrue(users.sellers().any { it.id == luis }) // pero sigue en la gestión
        assertTrue(users.loginList().none { it.id == luis }) // y no aparece al iniciar sesión
        // Al administrador no le afecta setActive (solo vendedores)
        users.setActive(admin, false, admin)
        assertNotNull(users.login(admin, "1234"))
    }

    @Test
    fun migracionDeV1aV2ConservaLosDatos() {
        // Base v1 real (el esquema guardado) con un dato, migrada a v2
        val v1 = File("src/commonMain/sqldelight/databases/1.db")
        val copy = File.createTempFile("colmado-v1", ".db").also { v1.copyTo(it, overwrite = true); it.deleteOnExit() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        driver.execute(null, "INSERT INTO location VALUES ('loc1','Área vieja','SALES_AREA',1,1,1,NULL,'dev')", 0)
        ColmadoDatabase.Schema.migrate(driver, 1, 2).value
        val migrated = createDatabase(driver)
        assertEquals("Área vieja", migrated.locationsQueries.selectById("loc1").executeAsOne().name)
        // Las tablas nuevas existen y funcionan
        migrated.currenciesQueries.insertCurrency("CUP", "Peso", "$", 1, 1, 1, "dev")
        assertEquals("CUP", migrated.currenciesQueries.selectBase().executeAsOne().code)
        driver.close()
    }
}
