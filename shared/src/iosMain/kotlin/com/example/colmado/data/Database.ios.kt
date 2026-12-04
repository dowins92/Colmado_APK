package com.example.colmado.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.example.colmado.db.ColmadoDatabase

actual class DatabaseDriverFactory {
    actual fun create(): SqlDriver = NativeSqliteDriver(
        schema = ColmadoDatabase.Schema,
        name = "colmado.db",
        onConfiguration = { it.copy(extendedConfig = it.extendedConfig.copy(foreignKeyConstraints = true)) },
    )
}

private val instance by lazy { createDatabase(DatabaseDriverFactory().create()) }

@Composable
actual fun rememberDatabase(): ColmadoDatabase = remember { instance }
