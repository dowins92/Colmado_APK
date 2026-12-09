package com.example.colmado.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.DesktopShopHost
import com.example.colmado.platform.formatDateTime
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.sql.DriverManager
import kotlin.system.exitProcess

@Composable
actual fun rememberDatabaseBackups(): DatabaseBackups = remember { DesktopBackups }

/**
 * Copias de seguridad en el PC: se guardan donde elija la dueña (una memoria USB, Documentos…) y
 * se restauran desde un archivo, también una copia enviada desde el móvil.
 */
object DesktopBackups : DatabaseBackups {
    override val supported = true
    override val shareLabel = "Abrir la carpeta de la copia"
    private val home get() = File(System.getProperty("user.home"), ".colmado")
    private var pending: File? = null
    private var lastExport: File? = null

    override fun export(): Result<ExportedBackup> = runCatching {
        val name = BackupInspector.fileName(formatDateTime(nowMillis()))
        val dialog = FileDialog(null as Frame?, "Guardar copia de seguridad", FileDialog.SAVE).apply { file = name; isVisible = true }
        val chosen = dialog.file ?: error("No se guardó la copia")
        val out = File(dialog.directory, if (chosen.endsWith(".db")) chosen else "$chosen.db")
        copyLiveDatabase(out)
        lastExport = out
        ExportedBackup(out.absolutePath, out.length(), inspect(out).getOrThrow())
    }

    /** En el PC «enviar» abre la carpeta donde quedó la copia (para llevarla a una USB o enviarla). */
    override fun share(backup: ExportedBackup) {
        val file = File(backup.fileName)
        runCatching { Desktop.getDesktop().open(file.parentFile) }
    }

    override fun pick(onPicked: (Result<BackupSummary>) -> Unit) {
        val dialog = FileDialog(null as Frame?, "Elegir copia de seguridad", FileDialog.LOAD).apply { isVisible = true }
        val name = dialog.file ?: return // cancelado
        onPicked(runCatching {
            val temp = File(home, "a-restaurar.db").apply { parentFile.mkdirs() }
            File(dialog.directory, name).copyTo(temp, overwrite = true)
            pending = temp
            inspect(temp).getOrThrow()
        })
    }

    override fun restorePicked(): Result<Unit> = runCatching {
        val source = pending ?: error("Primero elige la copia")
        inspect(source).getOrThrow()
        DesktopShopHost.close()
        saveSafetyCopy("antes-de-restaurar")
        closeDesktopDatabase()
        val target = desktopDatabaseFile()
        listOf("-wal", "-shm", "-journal").forEach { File(target.path + it).delete() }
        source.copyTo(target, overwrite = true)
        source.delete()
        restartApp()
    }

    override fun resetAll(): Result<Unit> = runCatching {
        DesktopShopHost.close()
        saveSafetyCopy("antes-de-reiniciar")
        closeDesktopDatabase()
        val target = desktopDatabaseFile()
        listOf("", "-wal", "-shm", "-journal").forEach { File(target.path + it).delete() }
        restartApp()
    }

    private val safetyDir get() = File(home, "respaldos-automaticos")

    override fun safetyCopies(): List<SafetyCopy> =
        safetyDir.listFiles()?.mapNotNull { SafetyCopy.parse(it.name, it.lastModified()) }?.sortedByDescending { it.savedAt } ?: emptyList()

    override fun pickSafetyCopy(copy: SafetyCopy): Result<BackupSummary> = runCatching {
        val file = File(safetyDir, copy.fileName)
        if (!file.exists()) error("Esa copia ya no está en el equipo")
        val temp = File(home, "a-restaurar.db")
        file.copyTo(temp, overwrite = true)
        pending = temp
        inspect(temp).getOrThrow()
    }

    private fun saveSafetyCopy(prefix: String) {
        val dir = File(home, "respaldos-automaticos").apply { mkdirs() }
        copyLiveDatabase(File(dir, "$prefix-${nowMillis()}.db"))
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }
    }

    /** Copia coherente de la base en uso, sin cerrarla. */
    private fun copyLiveDatabase(out: File) {
        out.delete()
        val driver = driverOf(desktopDatabase())
        val ok = runCatching { driver.execute(null, "VACUUM INTO '${out.absolutePath.replace("'", "''")}'", 0) }.isSuccess && out.exists()
        if (!ok) desktopDatabaseFile().copyTo(out, overwrite = true)
    }

    private fun inspect(file: File): Result<BackupSummary> = runCatching {
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}?open_mode=1").use { c ->
            BackupInspector.inspect({ sql ->
                c.createStatement().use { st ->
                    st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) } }
                }
            }, ColmadoDatabase.Schema.version).getOrThrow()
        }
    }.recoverCatching { e ->
        if (e is IllegalStateException) throw e
        error("Ese archivo no es una copia de seguridad de Colmado")
    }

    /** Vuelve a abrir Colmado (mismo programa y argumentos) y cierra este proceso. */
    private fun restartApp() {
        val info = ProcessHandle.current().info()
        val command = info.command().orElse(null)
        if (command != null) {
            runCatching { ProcessBuilder(listOf(command) + info.arguments().orElse(emptyArray()).toList()).inheritIO().start() }
        }
        exitProcess(0)
    }
}
