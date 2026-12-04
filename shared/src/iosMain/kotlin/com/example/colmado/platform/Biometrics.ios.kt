package com.example.colmado.platform

import androidx.compose.runtime.Composable

// Sin lector de huella en esta plataforma: solo PIN.
@Composable
actual fun rememberBiometricAuth(): BiometricAuth = NoBiometrics
