package com.example.colmado.ui.ventas

import com.example.colmado.ui.components.VentasIcon

/** Submódulos del Área de Venta. Los vendedores solo usan el Mostrador; el resto es del administrador. */
enum class VentasFeature(val title: String, val description: String, val icon: VentasIcon, val adminOnly: Boolean) {
    Mostrador("Mostrador", "Venta directa de productos", VentasIcon.Mostrador, false),
    VentasRealizadas("Ventas realizadas", "Historial de ventas", VentasIcon.Receipts, true),
    Devoluciones("Devoluciones", "Productos devueltos", VentasIcon.Returns, true),
    Clientes("Clientes", "Registro e historial", VentasIcon.Clients, true),
    CierresCaja("Cierres de caja", "Apertura, arqueo y cierre", VentasIcon.CashClose, true),
    Reportes("Reportes", "Ventas por período", VentasIcon.Reports, true),
}
