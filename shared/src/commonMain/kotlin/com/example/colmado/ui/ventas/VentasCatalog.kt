package com.example.colmado.ui.ventas

import com.example.colmado.ui.components.VentasIcon

/**
 * Submódulos del Área de Venta. Los vendedores usan todos; sus permisos configurables son acciones
 * dentro del Mostrador (descuentos, ventas en espera, otras monedas, compra de divisas).
 */
enum class VentasFeature(val title: String, val description: String, val icon: VentasIcon) {
    Mostrador("Mostrador", "Venta directa de productos", VentasIcon.Mostrador),
    MercanciaRecibida("Mercancía recibida", "Inicial y lo recibido en el turno", VentasIcon.Received),
    VentasRealizadas("Ventas realizadas", "Historial de ventas", VentasIcon.Receipts),
    HistorialProducto("Historial de producto", "Ventas y movimientos por turno", VentasIcon.History),
    Devoluciones("Devoluciones", "Productos devueltos", VentasIcon.Returns),
    Clientes("Clientes", "Registro e historial", VentasIcon.Clients),
    CierresCaja("Cierres de caja", "Apertura, arqueo y cierre", VentasIcon.CashClose),
    Reportes("Reportes", "Ventas por período", VentasIcon.Reports),
}
