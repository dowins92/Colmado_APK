package com.example.colmado.platform

import androidx.compose.runtime.Composable

@Composable
actual fun rememberReceiptPrinter(): ReceiptPrinter = NoReceiptPrinter
