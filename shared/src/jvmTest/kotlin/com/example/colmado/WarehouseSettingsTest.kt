package com.example.colmado

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.data.CostingMethod
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.DocumentInput
import com.example.colmado.data.DocumentType
import com.example.colmado.data.InventoryService
import com.example.colmado.data.LineInput
import com.example.colmado.data.LocationService
import com.example.colmado.data.Nomenclators
import com.example.colmado.data.PostResult
import com.example.colmado.data.Qty
import com.example.colmado.data.ReasonDirection
import com.example.colmado.data.UserService
import com.example.colmado.data.WarehouseSettings
import com.example.colmado.data.createDatabase
import com.example.colmado.data.newId
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WarehouseSettingsTest {
    private val device = "CLM-TEST-0000-0000-0000"
    private lateinit var db: ColmadoDatabase
    private lateinit var warehouse: WarehouseSettings
    private lateinit var admin: String
    private lateinit var area: String

    @BeforeTest
    fun setUp() {
        db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        admin = UserService(db, device).createAdmin("Ana", "1234")
        warehouse = WarehouseSettings(db, device)
        area = LocationService(db, device).all().first { it.kind == "SALES_AREA" }.id
    }

    private fun product(unitId: String = warehouse.units().first().id, categoryId: String? = null): String {
        val id = newId()
        db.catalogQueries.insertProduct(id, "Prod $id", categoryId, unitId, null, 100, 150, 0, null, 0, null, 1, 1, device)
        return id
    }

    @Test
    fun alInstalarSeCarganLosNomencladoresBasicos() {
        assertEquals(Nomenclators.DEFAULT_UNITS, warehouse.units().size)
        assertEquals(Nomenclators.DEFAULT_CATEGORIES, warehouse.categories().size)
        assertEquals(Nomenclators.DEFAULT_REASONS, warehouse.reasons().size)
        // Las sugerencias son lo que falta del nomenclador
        assertEquals(Nomenclators.units.size - Nomenclators.DEFAULT_UNITS, warehouse.suggestedUnits().size)
        assertTrue(warehouse.suggestedCategories().none { it == "Bebidas" })
        // Volver a sembrar no duplica
        DatabaseSeeder.ensureDefaults(db, device)
        assertEquals(Nomenclators.DEFAULT_CATEGORIES, warehouse.categories().size)
    }

    @Test
    fun unidadesNoSeRepitenNiSeQuitanSiEstanEnUso() {
        assertNull(warehouse.addUnit("Gramo", "g", true, admin))
        assertNotNull(warehouse.addUnit("gramo", "g", true, admin)) // repetida (sin importar mayúsculas)
        val gramo = warehouse.units().first { it.name == "Gramo" }
        assertTrue(warehouse.suggestedUnits().none { it.name == "Gramo" })
        product(unitId = gramo.id)
        assertNotNull(warehouse.deleteUnit(gramo.id, admin))
        assertNull(warehouse.updateUnit(gramo.id, "Gramo", "gr", true, admin))
        assertEquals("gr", warehouse.units().first { it.id == gramo.id }.abbreviation)
    }

    @Test
    fun categoriasSeRenombranYSoloSeQuitanSiEstanVacias() {
        assertNull(warehouse.addCategory("Cárnicos", admin))
        assertNotNull(warehouse.addCategory(" cárnicos ", admin))
        val carnicos = warehouse.categories().first { it.name == "Cárnicos" }
        assertNull(warehouse.renameCategory(carnicos.id, "Carnes", admin))
        val prod = product(categoryId = carnicos.id)
        assertNotNull(warehouse.deleteCategory(carnicos.id, admin))
        db.catalogQueries.softDeleteProduct(2, prod)
        assertNull(warehouse.deleteCategory(carnicos.id, admin))
        assertTrue(warehouse.categories().none { it.id == carnicos.id })
    }

    @Test
    fun motivosSeDesactivanYElAjusteLosExige() {
        assertNull(warehouse.addReason("Plaga o contaminación", ReasonDirection.OUT, admin))
        val merma = warehouse.reasons().first { it.name == "Merma" }
        warehouse.setReasonActive(merma.id, false, admin)
        assertTrue(warehouse.activeReasons().none { it.id == merma.id })

        val inventory = InventoryService(db, device)
        val p = product()
        val sinMotivo = inventory.post(DocumentInput(DocumentType.ADJUSTMENT, admin, listOf(LineInput(p, Qty.units(3))), toLocationId = area))
        assertIs<PostResult.Invalid>(sinMotivo)
        val error = warehouse.reasons().first { it.name == "Error de conteo" }
        val conMotivo = inventory.post(
            DocumentInput(DocumentType.ADJUSTMENT, admin, listOf(LineInput(p, Qty.units(3))), toLocationId = area, reasonId = error.id)
        )
        assertIs<PostResult.Posted>(conMotivo)
        assertEquals(error.id, db.documentsQueries.selectDocument(conMotivo.documentId).executeAsOne().reason_id)
    }

    @Test
    fun venderSinExistenciasSegunLaRegla() {
        val inventory = InventoryService(db, device, allowNegativeStock = warehouse::allowNegativeStock)
        val p = product()
        val sale = DocumentInput(DocumentType.SALE, admin, listOf(LineInput(p, Qty.units(1), unitPriceCents = 150)), fromLocationId = area)
        assertFalse(warehouse.allowNegativeStock())
        assertIs<PostResult.InsufficientStock>(inventory.post(sale))
        warehouse.setAllowNegativeStock(true, admin)
        assertIs<PostResult.Posted>(inventory.post(sale))
        assertEquals(-Qty.units(1), inventory.stockOf(p, area))
    }

    @Test
    fun ajustesDeStockYValoracion() {
        assertEquals(0, warehouse.defaultMinStockMilli())
        assertNull(warehouse.setDefaultMinStockMilli(5_000, admin))
        assertEquals(5_000, warehouse.defaultMinStockMilli())
        assertNotNull(warehouse.setDefaultMinStockMilli(-1, admin))
        assertFalse(warehouse.transferRequiresConfirmation())
        warehouse.setTransferRequiresConfirmation(true, admin)
        assertTrue(warehouse.transferRequiresConfirmation())
        assertEquals(CostingMethod.AVERAGE, warehouse.costingMethod())
        warehouse.setCostingMethod(CostingMethod.LAST, admin)
        assertEquals(CostingMethod.LAST, warehouse.costingMethod())
    }

    @Test
    fun numeracionConPrefijoYSoloHaciaArriba() {
        assertEquals("ENT", warehouse.prefix(DocumentType.RECEIPT))
        assertEquals(1, warehouse.nextNumber(DocumentType.RECEIPT))
        assertEquals("ENT-0001", warehouse.format(DocumentType.RECEIPT, 1))
        assertNotNull(warehouse.setPrefix(DocumentType.RECEIPT, "SAL", admin)) // ya lo usa Salidas
        assertNotNull(warehouse.setPrefix(DocumentType.RECEIPT, "E-1", admin)) // caracteres no válidos
        assertNull(warehouse.setPrefix(DocumentType.RECEIPT, "rec", admin))
        assertEquals("REC", warehouse.prefix(DocumentType.RECEIPT))

        // Continuar una numeración en papel: el próximo será el 120
        assertNull(warehouse.setNextNumber(DocumentType.RECEIPT, 120, admin))
        assertNotNull(warehouse.setNextNumber(DocumentType.RECEIPT, 50, admin)) // no se puede bajar
        val posted = InventoryService(db, device).post(
            DocumentInput(DocumentType.RECEIPT, admin, listOf(LineInput(product(), Qty.units(1))), toLocationId = area)
        )
        assertIs<PostResult.Posted>(posted)
        assertEquals(120, posted.number)
        assertEquals(121, warehouse.nextNumber(DocumentType.RECEIPT))
    }

    @Test
    fun migracionDeV3aV4ConservaLosDatos() {
        val v3 = File("src/commonMain/sqldelight/databases/3.db")
        val copy = File.createTempFile("colmado-v3", ".db").also { v3.copyTo(it, overwrite = true); it.deleteOnExit() }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${copy.absolutePath}", Properties())
        driver.execute(null, "INSERT INTO unit VALUES ('u1','Unidad','und.',0,1,1,NULL,'dev')", 0)
        ColmadoDatabase.Schema.migrate(driver, 3, 4).value
        val migrated = createDatabase(driver)
        assertEquals("Unidad", migrated.catalogQueries.selectUnits().executeAsOne().name)
        // Tras migrar se siembran los motivos y categorías que faltan, sin tocar las unidades existentes
        DatabaseSeeder.ensureDefaults(migrated, "dev")
        assertEquals(1, migrated.catalogQueries.selectUnits().executeAsList().size)
        assertEquals(Nomenclators.DEFAULT_REASONS, migrated.adjustmentReasonsQueries.selectReasons().executeAsList().size)
        driver.close()
    }
}
