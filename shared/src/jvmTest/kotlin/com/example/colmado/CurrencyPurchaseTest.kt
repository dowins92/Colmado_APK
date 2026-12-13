package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.CurrencyPurchaseService
import com.example.colmado.data.CurrencyPurchaseService.Result
import com.example.colmado.data.CurrencyService
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.LocationService
import com.example.colmado.data.Rates
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CurrencyPurchaseTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private var now = 1_000_000L
    private lateinit var db: ColmadoDatabase
    private lateinit var currencies: CurrencyService
    private lateinit var purchases: CurrencyPurchaseService
    private lateinit var admin: String
    private lateinit var area: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        admin = UserService(db, device).createAdmin("Ana", "1234")
        currencies = CurrencyService(db, device) { now++ }
        purchases = CurrencyPurchaseService(db, currencies, device) { now++ }
        area = LocationService(db, device).all().first { it.kind == "SALES_AREA" }.id
    }

    @Test
    fun comprarUsdPagaEnBaseConLaTasaVigente() {
        assertTrue(purchases.buyable().isEmpty()) // sin divisas con tasa no se compra nada
        currencies.add("USD", "Dólar", "US$", admin)
        assertTrue(purchases.buyable().isEmpty()) // aún sin tasa
        currencies.setRate("USD", Rates.parse("980")!!, admin)
        val usd = purchases.buyable().single()
        assertEquals(980_000_000, usd.rateMicro)

        db.cashQueries.open("caja1", area, admin, 1, 10_000_000, 1, 1, device) // fondo de 100 000 CUP
        // 100 USD a 980 → se pagan 98 000 CUP de la caja
        val r = purchases.buy("USD", 10_000, usd.rateMicro, admin, area)
        assertIs<Result.Done>(r)
        assertEquals(9_800_000, r.baseCents)
        val row = db.currencyPurchasesQueries.selectById(r.id).executeAsOne()
        assertEquals(980_000_000, row.rate_micro) // queda guardada la tasa usada
        assertEquals("caja1", row.cash_session_id)
    }

    @Test
    fun cadaMonedaUsaSuTasaYSeTotalizaPorMoneda() {
        currencies.add("USD", "Dólar", "US$", admin)
        currencies.add("EUR", "Euro", "€", admin)
        currencies.setRate("USD", Rates.parse("980")!!, admin)
        currencies.setRate("EUR", Rates.parse("1050")!!, admin)
        db.cashQueries.open("caja1", area, admin, 1, 20_000_000, 1, 1, device)
        purchases.buy("USD", 10_000, 980_000_000, admin, area)
        purchases.buy("USD", 5_000, 980_000_000, admin, area)
        purchases.buy("EUR", 2_000, 1_050_000_000, admin, area)

        val totals = purchases.totalsAt(area, 0, Long.MAX_VALUE).associateBy { it.currency_code }
        assertEquals(15_000, totals.getValue("USD").amount_currency_cents)
        assertEquals(14_700_000, totals.getValue("USD").base_cents)
        assertEquals(2, totals.getValue("USD").purchases)
        assertEquals(2_100_000, totals.getValue("EUR").base_cents) // 20 EUR × 1050
    }

    @Test
    fun rechazaTasaCambiadaMonedaInactivaYCantidadInvalida() {
        currencies.add("USD", "Dólar", "US$", admin)
        currencies.setRate("USD", Rates.parse("980")!!, admin)
        currencies.setRate("USD", Rates.parse("990")!!, admin) // el admin la cambia mientras el vendedor confirma
        assertIs<Result.Error>(purchases.buy("USD", 10_000, 980_000_000, admin, area))
        assertIs<Result.Error>(purchases.buy("USD", 0, 990_000_000, admin, area))
        assertIs<Result.Error>(purchases.buy("CUP", 10_000, 1_000_000, admin, area)) // la base no se compra
        currencies.setActive("USD", false, admin)
        assertIs<Result.Error>(purchases.buy("USD", 10_000, 990_000_000, admin, area))
        assertEquals(0, db.currencyPurchasesQueries.recentAt(area, 10).executeAsList().size)
    }

    @Test
    fun elEfectivoPagadoSeRestaDelTurnoDeCaja() {
        currencies.add("USD", "Dólar", "US$", admin)
        currencies.setRate("USD", Rates.parse("980")!!, admin)
        db.cashQueries.open("caja1", area, admin, 1, 5_000_000, 1, 1, device)
        purchases.buy("USD", 2_000, 980_000_000, admin, area) // 20 USD → 19 600 CUP
        assertEquals(1_960_000, purchases.cashPaidOutOf("caja1"))
        assertEquals("caja1", db.currencyPurchasesQueries.recentAt(area, 1).executeAsOne().cash_session_id)
    }

    @Test
    fun noSeCompraMasDeLoQueHayEnLaCaja() {
        currencies.add("USD", "Dólar", "US$", admin)
        currencies.setRate("USD", Rates.parse("980")!!, admin)
        // Con la caja cerrada no se compra
        val closed = purchases.buy("USD", 1_000, 980_000_000, admin, area)
        assertIs<Result.Error>(closed)
        assertTrue(closed.message.contains("cerrada"))
        assertEquals(null, purchases.cashAvailable(area))

        db.cashQueries.open("caja1", area, admin, 1, 1_000_000, 1, 1, device) // fondo de 10 000 CUP
        assertEquals(1_000_000, purchases.cashAvailable(area))
        // 20 USD = 19 600 CUP: no alcanza
        val tooMuch = purchases.buy("USD", 2_000, 980_000_000, admin, area)
        assertIs<Result.Error>(tooMuch)
        assertTrue(tooMuch.message.contains("no alcanza"), tooMuch.message)
        assertEquals(0, db.currencyPurchasesQueries.recentAt(area, 10).executeAsList().size)
        // 10 USD = 9 800 CUP: sí; quedan 200 CUP y ya no alcanza para otro dólar
        assertIs<Result.Done>(purchases.buy("USD", 1_000, 980_000_000, admin, area))
        assertEquals(20_000, purchases.cashAvailable(area))
        assertIs<Result.Error>(purchases.buy("USD", 100, 980_000_000, admin, area))
    }

    @Test
    fun migracionDeV2aV3ConservaLosDatos() {
        val v2 = File("src/commonMain/sqldelight/databases/2.db")
        val copy = File.createTempFile("colmado-v2", ".db").also { v2.copyTo(it, overwrite = true); it.deleteOnExit() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        driver.execute(null, "INSERT INTO currency VALUES ('USD','Dólar','US$',0,1,1,1,'dev')", 0)
        ColmadoDatabase.Schema.migrate(driver, 2, 3).value
        val migrated = createDatabase(driver)
        assertEquals("Dólar", migrated.currenciesQueries.selectAll().executeAsList().single().name)
        assertEquals(0, migrated.currencyPurchasesQueries.cashPaidOutOf("x").executeAsOne())
        driver.close()
    }
}
