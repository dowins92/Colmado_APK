package com.example.colmado.data

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.sync.ShopGuestService
import com.example.colmado.sync.ShopHostService
import java.io.File
import kotlin.system.exitProcess

private const val DB_NAME = "colmado.db"

@Composable
actual fun rememberDatabaseBackups(): DatabaseBackups {
    val context = LocalContext.current
    val backups = remember { AndroidBackups(context.applicationContext) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        backups.onPicked(uri?.let { u -> runCatching { context.contentResolver.openInputStream(u)!!.use { it.readBytes() } } })
    }
    return remember { backups.also { it.launch = { launcher.launch(arrayOf("*/*")) } } }
}

private class AndroidBackups(private val context: Context) : DatabaseBackups {
    override val supported = true
    var launch: () -> Unit = {}
    private var pending: ((Result<BackupSummary>) -> Unit)? = null
    private val dir get() = File(context.cacheDir, "respaldos").apply { mkdirs() }
    private val pendingFile get() = File(dir, "a-restaurar.db")

    override fun export(): Result<ExportedBackup> = runCatching {
        dir.listFiles()?.filter { it.name.startsWith("Colmado-respaldo-") }?.forEach { it.delete() } // solo la última
        val out = File(dir, BackupInspector.fileName(formatDateTime(nowMillis())))
        copyLiveDatabase(out)
        val summary = inspect(out).getOrThrow()
        ExportedBackup(out.name, out.length(), summary)
    }

    override fun share(backup: ExportedBackup) {
        val file = File(dir, backup.fileName)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.respaldos", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, backup.fileName)
            putExtra(Intent.EXTRA_TEXT, "Copia de seguridad de Colmado (${backup.fileName}). Guárdala en un lugar seguro.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Enviar copia de seguridad").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun pick(onPicked: (Result<BackupSummary>) -> Unit) {
        pending = onPicked
        launch()
    }

    fun onPicked(bytes: Result<ByteArray>?) {
        val callback = pending ?: return
        pending = null
        if (bytes == null) return // cancelado
        callback(runCatching {
            val data = bytes.getOrElse { error("No se pudo leer el archivo") }
            pendingFile.writeBytes(data)
            inspect(pendingFile).getOrThrow()
        }.onFailure { pendingFile.delete() })
    }

    override fun restorePicked(): Result<Unit> = runCatching {
        val source = pendingFile
        if (!source.exists()) error("Primero elige la copia")
        inspect(source).getOrThrow()
        // Nada debe escribir en la base mientras se cambia
        runCatching { ShopHostService.close(context) }
        runCatching { ShopGuestService.stop(context) }
        saveSafetyCopy("antes-de-restaurar")

        closeAndroidDatabase()
        val target = context.getDatabasePath(DB_NAME)
        listOf("-wal", "-shm", "-journal").forEach { File(target.path + it).delete() }
        source.copyTo(target, overwrite = true)
        source.delete()
        restartApp()
    }

    override fun resetAll(): Result<Unit> = runCatching {
        runCatching { ShopHostService.close(context) }
        runCatching { ShopGuestService.stop(context) }
        saveSafetyCopy("antes-de-reiniciar")
        closeAndroidDatabase()
        val target = context.getDatabasePath(DB_NAME)
        (listOf("", "-wal", "-shm", "-journal")).forEach { File(target.path + it).delete() }
        // Lo que depende de los datos del negocio también se olvida (enlace con la tienda, huella);
        // la licencia y la impresora elegida son del móvil y se conservan
        listOf("colmado_enlace", "colmado_huella").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        restartApp()
    }

    private val safetyDir get() = File(context.filesDir, "respaldos-automaticos")

    override fun safetyCopies(): List<SafetyCopy> =
        safetyDir.listFiles()?.mapNotNull { SafetyCopy.parse(it.name, it.lastModified()) }?.sortedByDescending { it.savedAt } ?: emptyList()

    override fun pickSafetyCopy(copy: SafetyCopy): Result<BackupSummary> = runCatching {
        val file = File(safetyDir, copy.fileName)
        if (!file.exists()) error("Esa copia ya no está en el móvil")
        file.copyTo(pendingFile, overwrite = true)
        inspect(pendingFile).getOrThrow()
    }.onFailure { pendingFile.delete() }

    /** Copia automática de la base actual antes de cambiarla (se conservan las 3 últimas). */
    private fun saveSafetyCopy(prefix: String) {
        val safety = File(context.filesDir, "respaldos-automaticos").apply { mkdirs() }
        copyLiveDatabase(File(safety, "$prefix-${nowMillis()}.db"))
        safety.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }
    }

    /** Copia coherente de la base en uso (sin cerrarla). */
    private fun copyLiveDatabase(out: File) {
        out.delete()
        val db = androidDatabase(context)
        val driver = driverOf(db)
        // VACUUM INTO (Android 11+) hace una copia compacta y coherente; si no, se vuelca el diario y se copia el archivo
        val vacuumed = runCatching { driver.execute(null, "VACUUM INTO '${out.absolutePath.replace("'", "''")}'", 0) }.isSuccess && out.exists()
        if (!vacuumed) {
            runCatching { driver.executeQuery(null, "PRAGMA wal_checkpoint(TRUNCATE)", { app.cash.sqldelight.db.QueryResult.Unit }, 0) }
            context.getDatabasePath(DB_NAME).copyTo(out, overwrite = true)
        }
    }

    private fun inspect(file: File): Result<BackupSummary> = runCatching {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { sqlite ->
            BackupInspector.inspect({ sql ->
                sqlite.rawQuery(sql, null).use { c ->
                    buildList { while (c.moveToNext()) add((0 until c.columnCount).map { i -> c.getString(i) }) }
                }
            }, ColmadoDatabase.Schema.version).getOrThrow()
        }
    }.recoverCatching { e ->
        if (e is IllegalStateException) throw e
        error("Ese archivo no es una copia de seguridad de Colmado")
    }

    /** Vuelve a abrir Colmado desde cero con la base restaurada. */
    private fun restartApp() {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
        context.startActivity(Intent.makeRestartActivityTask(launch.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        exitProcess(0)
    }
}
