package com.example.colmado.data

import androidx.compose.runtime.Composable

/** Lo que contiene una copia de seguridad (o la base actual), para mostrarlo antes de restaurar. */
data class BackupSummary(
    val schemaVersion: Long,
    val businessId: String?,
    val adminName: String,
    val products: Long,
    val sales: Long,
    val users: Long,
    /** Último documento registrado (venta, entrada…): da una idea de lo reciente que es la copia. */
    val lastActivity: Long?,
    // PIN del administrador de la copia: para restaurarla en un móvil nuevo hay que conocerlo
    internal val adminPinHash: String = "",
    internal val adminPinSalt: String = "",
) {
    fun acceptsAdminPin(pin: String): Boolean = adminPinHash.isNotEmpty() && PinHasher.hash(pin, adminPinSalt) == adminPinHash
}

/**
 * Comprueba que un archivo es una copia de Colmado que esta versión de la app puede abrir, y
 * resume su contenido. Trabaja con una consulta de solo lectura para no tocar el archivo.
 */
object BackupInspector {
    /** Ejecuta una consulta y devuelve sus filas como texto. */
    fun interface Query {
        fun rows(sql: String): List<List<String?>>
    }

    private val REQUIRED = listOf("app_user", "product", "document", "setting", "location", "inventory_movement")

    fun inspect(q: Query, appSchemaVersion: Long): Result<BackupSummary> = runCatching {
        val tables = q.rows("SELECT name FROM sqlite_master WHERE type = 'table'").mapNotNull { it.firstOrNull() }.toSet()
        if (!REQUIRED.all { it in tables }) error("Ese archivo no es una copia de seguridad de Colmado")
        val version = q.rows("PRAGMA user_version").firstOrNull()?.firstOrNull()?.toLongOrNull() ?: 0
        if (version <= 0) error("Ese archivo no es una copia de seguridad de Colmado")
        if (version > appSchemaVersion) error("La copia es de una versión más nueva de Colmado. Actualiza la app antes de restaurarla.")
        val integrity = q.rows("PRAGMA quick_check").firstOrNull()?.firstOrNull()
        if (integrity != "ok") error("La copia está dañada y no se puede restaurar")
        val adminRow = q.rows("SELECT name, pin_hash, pin_salt FROM app_user WHERE role = 'ADMIN' AND deleted_at IS NULL").firstOrNull()
        val admin = adminRow?.firstOrNull()
            ?: error("La copia no tiene administrador: no se podría entrar después de restaurarla")
        fun count(sql: String) = q.rows(sql).firstOrNull()?.firstOrNull()?.toLongOrNull() ?: 0
        BackupSummary(
            schemaVersion = version,
            businessId = q.rows("SELECT value FROM setting WHERE key = '${SyncEngine.KEY_BUSINESS_ID}'").firstOrNull()?.firstOrNull(),
            adminName = admin,
            adminPinHash = adminRow?.getOrNull(1) ?: "",
            adminPinSalt = adminRow?.getOrNull(2) ?: "",
            products = count("SELECT COUNT(*) FROM product WHERE deleted_at IS NULL"),
            sales = count("SELECT COUNT(*) FROM document WHERE type = 'SALE' AND status = 'CONFIRMED'"),
            users = count("SELECT COUNT(*) FROM app_user WHERE deleted_at IS NULL"),
            lastActivity = q.rows("SELECT MAX(created_at) FROM document").firstOrNull()?.firstOrNull()?.toLongOrNull(),
        )
    }

    /** "05/12/2026 17:30" → "Colmado-respaldo-2026-12-05-1730.db" */
    fun fileName(formattedDateTime: String): String {
        val (date, time) = formattedDateTime.split(' ').let { it[0] to it.getOrElse(1) { "0000" } }
        val (d, m, y) = date.split('/').let { Triple(it[0], it[1], it[2]) }
        return "Colmado-respaldo-$y-$m-$d-${time.replace(":", "")}.db"
    }
}

/** Resultado de exportar: el archivo listo para compartir. */
data class ExportedBackup(val fileName: String, val sizeBytes: Long, val summary: BackupSummary)

/**
 * Copias de seguridad de la base de datos del móvil. Exportar crea un archivo con toda la base
 * y lo comparte (WhatsApp, Telegram…). Restaurar reemplaza la base por la de una copia
 * (guardando antes la actual) y reinicia la app.
 */
interface DatabaseBackups {
    /** false en plataformas donde aún no está disponible. */
    val supported: Boolean

    fun export(): Result<ExportedBackup>

    /** Abre el diálogo del sistema para enviar la copia exportada. */
    fun share(backup: ExportedBackup)

    /** Texto del botón para enviar o guardar la copia. */
    val shareLabel: String get() = "Enviar por WhatsApp, Telegram…"

    /** Abre el selector de archivos; [onPicked] recibe la copia elegida ya comprobada. */
    fun pick(onPicked: (Result<BackupSummary>) -> Unit)

    /** Restaura la copia elegida con [pick]. Si sale bien, la app se reinicia y no vuelve. */
    fun restorePicked(): Result<Unit>

    /**
     * Deja Colmado como recién instalada: borra la base de datos (antes guarda una copia automática)
     * y el enlace con la tienda, y reinicia la app. La licencia de este móvil se conserva.
     */
    fun resetAll(): Result<Unit>

    /**
     * Copias automáticas que Colmado guardó en este equipo antes de reiniciar o de restaurar (la
     * más reciente primero). Sirven para deshacer un reinicio hecho por error.
     */
    fun safetyCopies(): List<SafetyCopy> = emptyList()

    /** Prepara una copia automática para restaurarla con [restorePicked]. */
    fun pickSafetyCopy(copy: SafetyCopy): Result<BackupSummary> = Result.failure(UnsupportedOperationException("No disponible"))
}

/** Copia automática guardada en el equipo: [reason] dice cuándo se hizo («Antes de reiniciar la app»…). */
data class SafetyCopy(val fileName: String, val savedAt: Long, val reason: String) {
    companion object {
        /** «antes-de-reiniciar-1765300000000.db» → copia con su fecha y su motivo. */
        fun parse(fileName: String, fallbackTime: Long): SafetyCopy? {
            if (!fileName.endsWith(".db")) return null
            val base = fileName.removeSuffix(".db")
            val time = base.substringAfterLast("-").toLongOrNull() ?: fallbackTime
            val reason = when {
                base.startsWith("antes-de-reiniciar") -> "Antes de reiniciar la app"
                base.startsWith("antes-de-restaurar") -> "Antes de restaurar una copia"
                else -> "Copia automática"
            }
            return SafetyCopy(fileName, time, reason)
        }
    }
}

@Composable
expect fun rememberDatabaseBackups(): DatabaseBackups

/** Para plataformas sin copias de seguridad todavía. */
object UnsupportedBackups : DatabaseBackups {
    override val supported = false
    private val no = Result.failure<Nothing>(UnsupportedOperationException("Disponible en Android"))
    override fun export(): Result<ExportedBackup> = no
    override fun share(backup: ExportedBackup) = Unit
    override fun pick(onPicked: (Result<BackupSummary>) -> Unit) = onPicked(no)
    override fun restorePicked(): Result<Unit> = no
    override fun resetAll(): Result<Unit> = no
}
