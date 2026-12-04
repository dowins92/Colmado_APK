package com.example.colmado.licencias

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * Colmado Licencias.
 * Uso normal: abre la ventana del generador.
 * `--init-keys`: crea el par de claves (si no existe) y muestra la clave pública por consola.
 */
fun main(args: Array<String>) {
    if ("--init-keys" in args) {
        val data = LicenciasData()
        val existed = data.hasKeys()
        val publicKey = data.createKeysIfMissing()
        println(if (existed) "Las claves ya existían en ${data.dir}" else "Claves creadas en ${data.dir}")
        println("CLAVE_PUBLICA=$publicKey")
        return
    }
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Colmado Licencias · KHRONOS DeV",
            state = rememberWindowState(width = 1240.dp, height = 820.dp),
        ) {
            LicenciasApp()
        }
    }
}
