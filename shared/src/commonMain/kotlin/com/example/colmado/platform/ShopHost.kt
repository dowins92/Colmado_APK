package com.example.colmado.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import com.example.colmado.data.ShopInvite

/** Estado de la «tienda abierta» en el móvil de la dueña. */
sealed interface ShopHostStatus {
    data object Closed : ShopHostStatus
    data object Starting : ShopHostStatus
    /** Abierta: [invite] es lo que va en el QR; [hotspot] indica si se creó un punto de acceso propio. */
    data class Open(val invite: ShopInvite, val hotspot: Boolean) : ShopHostStatus
    data class Failed(val message: String) : ShopHostStatus
}

/** [contacts]: último contacto de cada móvil (código → hora); [log]: últimos intercambios, el más reciente primero. */
data class ShopHostState(
    val status: ShopHostStatus = ShopHostStatus.Closed,
    val contacts: Map<String, Long> = emptyMap(),
    val log: List<String> = emptyList(),
)

interface ShopHostController {
    val state: State<ShopHostState>

    /** Abre la tienda: con [hotspot] crea un punto de acceso propio; si no, usa la Wi-Fi a la que ya está conectado. */
    fun open(hotspot: Boolean)
    fun close()

    /** Puede crear un Wi-Fi propio (móvil Android). El PC usa siempre la red del local. */
    val supportsHotspot: Boolean get() = true
}

/** Controlador de la tienda abierta, o null si esta plataforma no puede hacer de móvil principal. */
@Composable
expect fun rememberShopHost(): ShopHostController?
