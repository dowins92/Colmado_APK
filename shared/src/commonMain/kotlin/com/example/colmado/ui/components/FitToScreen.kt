package com.example.colmado.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density

/**
 * Ajusta una pantalla "de portada" al alto del móvil: se mide a tamaño normal y, si no cabe,
 * se reduce todo en la misma proporción (textos, tarjetas y dibujos) para que ocupe justo la
 * pantalla sin hacer scroll. En pantallas grandes se queda a tamaño normal.
 */
@Composable
fun FitToScreen(modifier: Modifier = Modifier, minScale: Float = 0.62f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    SubcomposeLayout(modifier) { c ->
        // 1) Alto natural, sin límite de alto
        val natural = subcompose("medir") { content() }
            .map { it.measure(Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth)) }
            .maxOfOrNull { it.height } ?: 0
        // 2) Si no cabe, se reduce la escala (dp y sp) para que quepa justo
        val scale = if (c.hasBoundedHeight && natural > c.maxHeight) (c.maxHeight.toFloat() / natural).coerceAtLeast(minScale) else 1f
        val scaled = Density(density.density * scale, density.fontScale)
        val height = if (c.hasBoundedHeight) c.maxHeight else natural
        val placeables = subcompose("pantalla") { CompositionLocalProvider(LocalDensity provides scaled) { content() } }
            .map { it.measure(Constraints.fixed(c.maxWidth, height)) }
        layout(c.maxWidth, height) { placeables.forEach { it.place(0, 0) } }
    }
}
