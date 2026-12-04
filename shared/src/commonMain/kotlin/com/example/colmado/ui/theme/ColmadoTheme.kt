package com.example.colmado.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Paleta de marca de Colmado. */
object ColmadoColors {
    val Navy = Color(0xFF0B2A6B)
    val NavyDeep = Color(0xFF071D4F)
    val NavyText = Color(0xFF0E2A5E)
    val Blue = Color(0xFF1E63D6)
    val BlueLight = Color(0xFF3D8BFF)
    val BlueSoft = Color(0xFF2F6FD6)
    val Orange = Color(0xFFF7851E)
    val OrangeDark = Color(0xFFE8670C)
    val OrangeLight = Color(0xFFFF9F45)
    val Background = Color(0xFFF4F8FE)
    val BackgroundBottom = Color(0xFFE2ECFB)
    val Ink = Color(0xFF1B2440)
    val InkLight = Color(0xFF2B3656)
    val Cardboard = Color(0xFFE8B46C)
    val CardboardShade = Color(0xFFD39A4E)
    val CardboardTape = Color(0xFFF3CD92)
    val Skyline = Color(0xFF8FB0E8)
}

private val ColmadoColorScheme = lightColorScheme(
    primary = ColmadoColors.Blue,
    onPrimary = Color.White,
    secondary = ColmadoColors.Orange,
    onSecondary = Color.White,
    background = ColmadoColors.Background,
    onBackground = ColmadoColors.NavyText,
    surface = Color.White,
    onSurface = ColmadoColors.NavyText,
)

@Composable
fun ColmadoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ColmadoColorScheme, content = content)
}
