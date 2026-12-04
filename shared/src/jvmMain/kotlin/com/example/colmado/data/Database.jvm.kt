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
    actual fun create(): SqlDriver = JdbcSqliteDriver(
        url = url,
        properties = Properties().apply { put("foreign_keys", "true") },
        schema = ColmadoDatabase.Schema,
    )

    companion object {
        const val IN_MEMORY = JdbcSqliteDriver.IN_MEMORY

        fun defaultUrl(): String {
            val dir = File(System.getProperty("user.home"), ".colmado").apply { mkdirs() }
            return "jdbc:sqlite:" + File(dir, "colmado.db").absolutePath
        }
    }
}

private val instance by lazy { createDatabase(DatabaseDriverFactory().create()) }

@Composable
actual fun rememberDatabase(): ColmadoDatabase = remember { instance }
