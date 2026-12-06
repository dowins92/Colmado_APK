package com.example.colmado.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Aviso de que llegaron datos de otro equipo (una venta de un móvil, un cambio del PC…). Las
 * pantallas que muestran totales lo escuchan para actualizarse solas, sin salir y volver a entrar.
 */
object DataChanges {
    private val counter = MutableStateFlow(0L)
    val version: StateFlow<Long> = counter

    fun notifyChanged() = counter.update { it + 1 }
}

/** Cambia cada vez que llegan datos de otro equipo: úsalo como clave de `remember`. */
@Composable
fun rememberDataVersion(): Long = DataChanges.version.collectAsState().value
