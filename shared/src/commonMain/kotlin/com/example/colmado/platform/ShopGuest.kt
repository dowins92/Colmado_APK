package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State

/** Estado del enlace con la tienda en el móvil de la vendedora. */
sealed interface ShopGuestStatus {
    data object Idle : ShopGuestStatus
    /** Trabajando: [step] dice qué está haciendo («Conectando al Wi-Fi…»). */
    data class Working(val step: String) : ShopGuestStatus
    /** Unido al negocio: recibió [rows] registros. */
    data class Joined(val rows: Int) : ShopGuestStatus
    /** Enlazado y al día; [lastSync] es la hora del último intercambio. */
    data class Connected(val lastSync: Long, val received: Int, val sent: Int, val peers: List<String> = emptyList()) : ShopGuestStatus
    /** Se perdió la conexión: sigue reintentando. */
    data class Reconnecting(val message: String) : ShopGuestStatus
    data class Failed(val message: String) : ShopGuestStatus
}

data class ShopGuestState(val status: ShopGuestStatus = ShopGuestStatus.Idle, val log: List<String> = emptyList())

interface ShopGuestController {
    val state: State<ShopGuestState>

    /** «Importar datos»: escanea el QR de la dueña, se conecta y recibe la copia completa del negocio. */
    fun scanAndJoin(deviceName: String)

    /** Cada jornada: escanea el QR de la tienda abierta y se mantiene sincronizado. */
    fun scanAndConnect()
    fun disconnect()

    /** Este móvil se unió a una tienda (es un móvil de venta): su enlace no depende de quién entre. */
    val isShopGuestDevice: Boolean
}

/** Controlador del enlace con la tienda, o null si esta plataforma no lo admite. */
@Composable
expect fun rememberShopGuest(): ShopGuestController?

/**
 * ¿Está la tienda de este negocio ([businessId]) anunciándose en la red local? Sirve para avisar
 * al móvil que aún no está enlazado. Con [businessId] null no busca.
 */
@Composable
expect fun rememberShopOnNetwork(businessId: String?): Boolean
