package com.example.colmado.ui.ventas

import com.example.colmado.data.SellerPermission
import com.example.colmado.ui.components.VentasIcon

/** Submódulos del Área de Venta y el permiso que necesita un vendedor para usarlos. */
enum class VentasFeature(val title: String, val description: String, val icon: VentasIcon, val permission: SellerPermission) {
    Mostrador("Mostrador", "Venta directa de productos", VentasIcon.Mostrador, SellerPermission.SELL),
    VentasRealizadas("Ventas realizadas", "Historial de ventas", VentasIcon.Receipts, SellerPermission.SALES_HISTORY),
    Devoluciones("Devoluciones", "Productos devueltos", VentasIcon.Returns, SellerPermission.RETURNS),
    Clientes("Clientes", "Registro e historial", VentasIcon.Clients, SellerPermission.CUSTOMERS),
    CierresCaja("Cierres de caja", "Apertura, arqueo y cierre", VentasIcon.CashClose, SellerPermission.CASH_CLOSE),
    Reportes("Reportes", "Ventas por período", VentasIcon.Reports, SellerPermission.REPORTS),
}
