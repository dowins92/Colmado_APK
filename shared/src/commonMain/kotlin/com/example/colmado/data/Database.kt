package com.example.colmado.data

import androidx.compose.runtime.Composable
import app.cash.sqldelight.db.SqlDriver
import com.example.colmado.db.ColmadoDatabase
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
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

fun createDatabase(driver: SqlDriver): ColmadoDatabase = ColmadoDatabase(driver).also { drivers[it] = driver }

/** Driver de cada base abierta: la sincronización lee y escribe filas de forma genérica. */
private val drivers = HashMap<ColmadoDatabase, SqlDriver>()

fun driverOf(db: ColmadoDatabase): SqlDriver = drivers[db] ?: error("Base de datos no abierta con createDatabase()")

/** Identificadores globales (UUID): dos dispositivos nunca generan el mismo id, requisito para sincronizar. */
@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/**
 * Milisegundos desde 1970 (UTC), como reloj lógico híbrido: nunca retrocede ni se repite en este
 * proceso y avanza hasta la hora de los cambios recibidos de otros dispositivos. Así "el último
 * cambio gana" ordena bien las ediciones aunque los relojes de los móviles no coincidan.
 */
fun nowMillis(): Long = SyncClock.now()

@OptIn(ExperimentalAtomicApi::class, ExperimentalTime::class)
object SyncClock {
    private val last = AtomicLong(0)

    /** Un reloj remoto más de un día por delante se considera mal configurado y se ignora. */
    private const val MAX_DRIFT_MS = 24L * 60 * 60 * 1000

    fun wallClock(): Long = Clock.System.now().toEpochMilliseconds()

    fun now(): Long {
        while (true) {
            val prev = last.load()
            val next = maxOf(wallClock(), prev + 1)
            if (last.compareAndSet(prev, next)) return next
        }
    }

    /** Se llama al recibir cambios: el reloj local alcanza la hora del cambio remoto. */
    fun observe(remoteMillis: Long) {
        if (remoteMillis - wallClock() > MAX_DRIFT_MS) return
        while (true) {
            val prev = last.load()
            if (remoteMillis <= prev || last.compareAndSet(prev, remoteMillis)) return
        }
    }
}

/** Cantidades en milésimas: 1 unidad = 1000; 0,25 kg = 250. */
object Qty {
    const val ONE = 1000L
    fun units(n: Int): Long = n * ONE
}
