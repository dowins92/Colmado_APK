package com.example.colmado.data

import androidx.compose.runtime.Composable
import app.cash.sqldelight.db.SqlDriver
import com.example.colmado.db.ColmadoDatabase

// La versión web aún no tiene base de datos local.
actual class DatabaseDriverFactory {
    actual fun create(): SqlDriver = throw UnsupportedOperationException("Base de datos no disponible en la versión web")
}

@Composable
actual fun rememberDatabase(): ColmadoDatabase = throw UnsupportedOperationException("Base de datos no disponible en la versión web")
