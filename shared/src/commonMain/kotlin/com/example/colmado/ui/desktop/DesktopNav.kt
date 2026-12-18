package com.example.colmado.ui.desktop

import com.example.colmado.ui.admin.AdminSection
import com.example.colmado.ui.almacen.AlmacenFeature
import com.example.colmado.ui.ventas.VentasFeature

/** Icono del menú lateral para cada pantalla. */
fun desktopIcon(f: VentasFeature): DIcon = when (f) {
    VentasFeature.Mostrador -> DIcon.Cart
    VentasFeature.MercanciaRecibida -> DIcon.BoxIn
    VentasFeature.VentasRealizadas -> DIcon.Receipt
    VentasFeature.HistorialProducto -> DIcon.Search
    VentasFeature.Devoluciones -> DIcon.Undo
    VentasFeature.Clientes -> DIcon.Users
    VentasFeature.CierresCaja -> DIcon.Wallet
    VentasFeature.Reportes -> DIcon.BarChart
}

fun desktopIcon(f: AlmacenFeature): DIcon = when (f) {
    AlmacenFeature.Inventario -> DIcon.Boxes
    AlmacenFeature.Productos -> DIcon.Package
    AlmacenFeature.Entradas -> DIcon.BoxIn
    AlmacenFeature.Salidas -> DIcon.BoxOut
    AlmacenFeature.Transferencias -> DIcon.Transfer
    AlmacenFeature.ConteoFisico -> DIcon.ClipboardCheck
    AlmacenFeature.Auditoria -> DIcon.Clock
    AlmacenFeature.Proveedores -> DIcon.Truck
    AlmacenFeature.OrdenesCompra -> DIcon.FileText
    AlmacenFeature.Reportes -> DIcon.BarChart
    AlmacenFeature.Alertas -> DIcon.Alert
    AlmacenFeature.Configuracion -> DIcon.Gear
}

fun desktopIcon(s: AdminSection): DIcon = when (s) {
    AdminSection.Users -> DIcon.Users
    AdminSection.Staff -> DIcon.Coins
    AdminSection.Sync -> DIcon.Sync
    AdminSection.Currencies -> DIcon.Coins
    AdminSection.Taxes -> DIcon.Percent
    AdminSection.Locations -> DIcon.MapPin
    AdminSection.License -> DIcon.Key
    AdminSection.Audit -> DIcon.Shield
    AdminSection.WarehouseConfig -> DIcon.Gear
    AdminSection.Backup -> DIcon.Save
    AdminSection.Reset -> DIcon.Trash
}
