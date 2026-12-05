package com.example.colmado.data

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.example.colmado.db.ColmadoDatabase

actual class DatabaseDriverFactory(private val context: Context) {
    actual fun create(): SqlDriver = AndroidSqliteDriver(
        schema = ColmadoDatabase.Schema,
        context = context.applicationContext,
        name = "colmado.db",
        callback = object : AndroidSqliteDriver.Callback(ColmadoDatabase.Schema) {
            override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
            }
        },
    )
}

private var instance: ColmadoDatabase? = null

/** Base única del proceso; también la usan los servicios en segundo plano (sincronización). */
@Synchronized
fun androidDatabase(context: Context): ColmadoDatabase =
    instance ?: createDatabase(DatabaseDriverFactory(context).create()).also { instance = it }

@Composable
actual fun rememberDatabase(): ColmadoDatabase {
    val context = LocalContext.current
    return remember { androidDatabase(context) }
}

/** Cierra la base del proceso (antes de reemplazar el archivo al restaurar una copia). */
@Synchronized
fun closeAndroidDatabase() {
    instance?.let { runCatching { driverOf(it).close() } }
    instance = null
}
