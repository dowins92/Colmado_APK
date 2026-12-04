package com.example.colmado

import androidx.compose.runtime.Composable

/** Intercepta el botón "atrás" del sistema (solo tiene efecto en Android). */
@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)
