package com.example.colmado

import com.example.colmado.data.BackupInspector
import com.example.colmado.data.DatabaseDriverFactory
import com.example.colmado.data.DatabaseSeeder
import com.example.colmado.data.SampleData
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.UserService
import com.example.colmado.data.createDatabase
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupTest {
    private val device = "CLM-TEST-0000-0000-0000"

    /** Lee un archivo SQLite como lo hace la app al revisar una copia (solo lectura). */
    private fun inspect(file: File) = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { c ->
        BackupInspector.inspect({ sql ->
            c.createStatement().use { st ->
                st.executeQuery(sql).use { rs ->
                    buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) }
                }
            }
        }, ColmadoDatabase.Schema.version)
    }

    private fun shopFile(): File {
        val file = File.createTempFile("colmado-backup", ".db").also { it.delete(); it.deleteOnExit() }
        val driver = DatabaseDriverFactory("jdbc:sqlite:${file.absolutePath}").create()
        val db = createDatabase(driver)
        DatabaseSeeder.ensureDefaults(db, device)
        val admin = UserService(db, device).createAdmin("Ana", "1234")
        SampleData.load(db, device, admin).getOrThrow()
        driver.close()
        return file
    }

    @Test
    fun unaCopiaDeColmadoSeReconoce() {
        val s = inspect(shopFile()).getOrThrow()
        assertEquals("Ana", s.adminName)
        assertEquals(19, s.products)
        assertEquals(ColmadoDatabase.Schema.version, s.schemaVersion)
        assertTrue(s.businessId != null)
    }

    @Test
    fun seRechazaLoQueNoEsUnaCopia() {
        val other = File.createTempFile("otra", ".db").also { it.delete(); it.deleteOnExit() }
        DriverManager.getConnection("jdbc:sqlite:${other.absolutePath}").use { it.createStatement().execute("CREATE TABLE notas(x TEXT)") }
        assertTrue(inspect(other).exceptionOrNull()!!.message!!.contains("no es una copia"))
        // Una copia de una versión más nueva de la app tampoco
        val newer = shopFile()
        DriverManager.getConnection("jdbc:sqlite:${newer.absolutePath}").use { it.createStatement().execute("PRAGMA user_version = 99") }
        assertTrue(inspect(newer).exceptionOrNull()!!.message!!.contains("más nueva"))
    }

    @Test
    fun nombreDelArchivo() {
        assertEquals("Colmado-respaldo-2026-12-05-1730.db", BackupInspector.fileName("05/12/2026 17:30"))
    }

    @Test
    fun siOtroMovilVaPorDelanteSeLeMandaTodo() {
        val db = createDatabase(DatabaseDriverFactory(DatabaseDriverFactory.IN_MEMORY).create())
        DatabaseSeeder.ensureDefaults(db, device)
        val sync = SyncEngine(db, device)
        val all = sync.exportAll()
        // Tras restaurar una copia antigua, el cursor del otro móvil es mayor que lo que hay aquí
        val ahead = sync.exportChanges(sync.currentSeq() + 500)
        assertEquals(all.rowCount, ahead.rowCount)
        assertTrue(!ahead.full)
    }
}

class BackupPinTest {
    @Test
    fun soloConElPinDelAdministradorDeLaCopia() {
        val device = "CLM-TEST-0000-0000-0000"
        val file = File.createTempFile("colmado-pin", ".db").also { it.delete(); it.deleteOnExit() }
        val driver = DatabaseDriverFactory("jdbc:sqlite:${file.absolutePath}").create()
        val db = createDatabase(driver)
        DatabaseSeeder.ensureDefaults(db, device)
        UserService(db, device).createAdmin("Ana", "2468")
        driver.close()
        val s = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { c ->
            BackupInspector.inspect({ sql ->
                c.createStatement().use { st -> st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) } } }
            }, ColmadoDatabase.Schema.version).getOrThrow()
        }
        assertTrue(s.acceptsAdminPin("2468"))
        assertTrue(!s.acceptsAdminPin("1234"))
    }
}
