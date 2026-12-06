package com.example.colmado.platform

import androidx.compose.runtime.Composable

// El enlace con la tienda (QR y Wi-Fi) solo existe en Android.
@Composable
actual fun rememberShopGuest(): ShopGuestController? = null

@Composable
actual fun rememberShopOnNetwork(businessId: String?): Boolean = false
