package com.example.colmado.data

import androidx.compose.runtime.Composable
import app.cash.sqldelight.db.SqlDriver
import com.example.colmado.db.ColmadoDatabase
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Abre (y crea o migra si hace falta) la base de datos local con las claves foráneas activadas. */
expect class DatabaseDriverFactory {
    fun create(): SqlDriver
}

/** Base de datos de la app, única por proceso. */
@Composable
expect fun rememberDatabase(): ColmadoDatabase

fun createDatabase(driver: SqlDriver): ColmadoDatabase = ColmadoDatabase(driver)

/** Identificadores globales (UUID): dos dispositivos nunca generan el mismo id, requisito para sincronizar. */
@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/** Milisegundos desde 1970 (UTC). */
@OptIn(ExperimentalTime::class)
fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

/** Cantidades en milésimas: 1 unidad = 1000; 0,25 kg = 250. */
object Qty {
    const val ONE = 1000L
    fun units(n: Int): Long = n * ONE
}
