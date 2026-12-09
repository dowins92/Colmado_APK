package com.example.colmado.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.colmado.db.ColmadoDatabase
import java.io.File
import java.util.Properties

/** Escritorio: %USERPROFILE%\.colmado\colmado.db; con [url] = "jdbc:sqlite:" se usa una base en memoria (tests). */
actual class DatabaseDriverFactory(private val url: String = defaultUrl()) {
    actual fun create(): SqlDriver {
        // Primero se migra con las claves foráneas desactivadas (como en Android, donde se activan
        // en onOpen): algunas migraciones rehacen tablas a las que apuntan otras, y SQLite exige
        // hacerlo así. Después se abre la base normal, ya al día y con las claves activas.
        if (url != IN_MEMORY) JdbcSqliteDriver(url = url, properties = Properties(), schema = ColmadoDatabase.Schema).close()
        return JdbcSqliteDriver(
            url = url,
            properties = Properties().apply { put("foreign_keys", "true") },
            schema = ColmadoDatabase.Schema,
        )
    }

    companion object {
        const val IN_MEMORY = JdbcSqliteDriver.IN_MEMORY

        fun defaultUrl(): String {
            val dir = File(System.getProperty("user.home"), ".colmado").apply { mkdirs() }
            return "jdbc:sqlite:" + File(dir, "colmado.db").absolutePath
        }
    }
}

private var instance: ColmadoDatabase? = null

/** Base única del proceso (la usan la app y el servidor de la tienda). */
@Synchronized
fun desktopDatabase(): ColmadoDatabase = instance ?: createDatabase(DatabaseDriverFactory().create()).also { instance = it }

/** Cierra la base (antes de reemplazar el archivo al restaurar o reiniciar). */
@Synchronized
fun closeDesktopDatabase() {
    instance?.let { runCatching { driverOf(it).close() } }
    instance = null
}

/** Archivo de la base de datos de escritorio. */
fun desktopDatabaseFile(): File = File(System.getProperty("user.home"), ".colmado/colmado.db")

@Composable
actual fun rememberDatabase(): ColmadoDatabase = remember { desktopDatabase() }
