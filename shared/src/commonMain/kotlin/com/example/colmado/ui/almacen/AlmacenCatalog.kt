package com.example.colmado.ui.almacen

import com.example.colmado.ui.components.AlmacenIcon

/** Submódulos (funcionalidades) del módulo Almacén. */
enum class AlmacenFeature(val title: String, val icon: AlmacenIcon, val bullets: List<String>) {
    Inventario(
        "Inventario general", AlmacenIcon.Boxes,
        listOf("Existencias actuales", "Stock mínimo y máximo", "Costo y precio", "Valoración del inventario", "Filtros por categoría y almacén"),
    ),
    Productos(
        "Productos", AlmacenIcon.Barcode,
        listOf("Alta y edición", "Categorías y subcategorías", "Códigos de barras", "Unidades de medida", "Presentaciones y conversiones"),
    ),
    Entradas(
        "Entradas", AlmacenIcon.BoxIn,
        listOf("Compras a proveedores", "Recepción de mercancías", "Devoluciones de ventas", "Entradas por ajustes", "Registro de documentos"),
    ),
    Salidas(
        "Salidas", AlmacenIcon.BoxOut,
        listOf("Hacia áreas de venta", "Consumo interno", "Mermas y dañados", "Devoluciones a proveedores", "Salidas por ajustes"),
    ),
    Transferencias(
        "Transferencias", AlmacenIcon.Transfer,
        listOf("Entre almacenes", "Entre áreas de venta", "Solicitudes", "Confirmación de recepción", "Seguimiento del estado"),
    ),
    ConteoFisico(
        "Conteo físico", AlmacenIcon.Clipboard,
        listOf("Crear inventarios físicos", "Conteo por productos", "Físico vs. sistema", "Diferencias y ajustes", "Cierre del inventario"),
    ),
    Auditoria(
        "Auditoría", AlmacenIcon.Audit,
        listOf("Historial de movimientos", "Usuario de la operación", "Fecha y hora", "Modificaciones", "Anulación de documentos"),
    ),
    Proveedores(
        "Proveedores", AlmacenIcon.Truck,
        listOf("Registro de proveedores", "Datos de contacto", "Historial de compras", "Productos suministrados"),
    ),
    OrdenesCompra(
        "Órdenes de compra", AlmacenIcon.PurchaseOrder,
        listOf("Solicitudes de abastecimiento", "Órdenes pendientes", "Recepciones parciales o completas", "Seguimiento de compras"),
    ),
    Reportes(
        "Reportes", AlmacenIcon.Chart,
        listOf("Existencias actuales", "Más y menos movidos", "Entradas y salidas por período", "Valor del inventario", "Pérdidas y mermas"),
    ),
    Alertas(
        "Alertas", AlmacenIcon.Alert,
        listOf("Stock mínimo", "Productos agotados", "Próximos a vencer", "Pendientes de recepción"),
    ),
    Configuracion(
        "Configuración de almacén", AlmacenIcon.Gear,
        listOf("Almacenes", "Ubicaciones físicas", "Tipos de movimientos", "Motivos de ajustes", "Permisos de usuarios"),
    ),
}

/** Agrupaciones que se muestran en el menú principal de Almacén. */
enum class AlmacenGroup(
    val title: String,
    val description: String,
    val icon: AlmacenIcon,
    val features: List<AlmacenFeature>,
) {
    Inventario("Inventario", "Stock y productos", AlmacenIcon.Boxes,
        listOf(AlmacenFeature.Inventario, AlmacenFeature.Productos)),
    Operaciones("Operaciones", "Movimientos de mercancía", AlmacenIcon.Operations,
        listOf(AlmacenFeature.Entradas, AlmacenFeature.Salidas, AlmacenFeature.Transferencias)),
    Control("Control", "Conteo y auditoría", AlmacenIcon.Clipboard,
        listOf(AlmacenFeature.ConteoFisico, AlmacenFeature.Auditoria)),
    Abastecimiento("Abastecimiento", "Proveedores y compras", AlmacenIcon.Truck,
        listOf(AlmacenFeature.Proveedores, AlmacenFeature.OrdenesCompra)),
    Analisis("Análisis", "Reportes y alertas", AlmacenIcon.Chart,
        listOf(AlmacenFeature.Reportes, AlmacenFeature.Alertas)),
    Administracion("Administración", "Ajustes del almacén", AlmacenIcon.Gear,
        listOf(AlmacenFeature.Configuracion)),
}
