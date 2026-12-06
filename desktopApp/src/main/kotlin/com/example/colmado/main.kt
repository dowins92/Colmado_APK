package com.example.colmado

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

/**
 * Colmado para PC: se abre maximizada (F11 alterna la pantalla completa) y la interfaz se escala
 * con el ancho de la pantalla para que no se vea estirada ni con letra pequeña en monitores grandes.
 */
fun main() = application {
    // Si la tienda estaba abierta, se vuelve a abrir sola (los móviles se reconectan sin escanear)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            com.example.colmado.platform.DesktopShopHost.autoOpen()
            com.example.colmado.platform.DesktopPeerSync.start()
            kotlinx.coroutines.delay(30_000) // por si al arrancar aún no había red
        }
    }
    val state = rememberWindowState(placement = WindowPlacement.Maximized, size = DpSize(1280.dp, 800.dp))
    Window(
        onCloseRequest = ::exitApplication,
        title = "Colmado · KHRONOS DeV",
        state = state,
        icon = painterResource("colmado.png"),
        onPreviewKeyEvent = { e ->
            if (e.type == KeyEventType.KeyDown && e.key == Key.F11) {
                state.placement = if (state.placement == WindowPlacement.Fullscreen) WindowPlacement.Maximized else WindowPlacement.Fullscreen
                true
            } else false
        },
    ) {
        window.minimumSize = Dimension(1000, 680)
        DesktopScale { App(desktop = true) }
    }
}

/**
 * Escala la interfaz como si la pantalla midiera ~1280 dp de ancho (y como mínimo ~760 dp de alto):
 * en un monitor de 1920 px todo se ve 1,5 veces más grande y proporcionado.
 */
@androidx.compose.runtime.Composable
private fun DesktopScale(content: @androidx.compose.runtime.Composable () -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints {
        val byWidth = maxWidth.value / 1280f
        val byHeight = maxHeight.value / 760f
        val scale = minOf(byWidth, byHeight).coerceIn(1f, 1.6f)
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) { content() }
    }
}
