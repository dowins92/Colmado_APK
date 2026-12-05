package com.example.colmado.platform

import androidx.compose.runtime.Composable

// Solo Android puede abrir la tienda (punto de acceso y servidor local).
@Composable
actual fun rememberShopHost(): ShopHostController? = null
