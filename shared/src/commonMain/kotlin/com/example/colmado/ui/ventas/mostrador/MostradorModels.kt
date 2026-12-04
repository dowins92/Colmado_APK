package com.example.colmado.ui.ventas.mostrador

import androidx.compose.ui.graphics.Color
import com.example.colmado.ui.components.ProductShape
import kotlin.math.roundToLong

/** Categorías del catálogo del mostrador. */
enum class ProductCategory(val label: String) {
    Bebidas("Bebidas"),
    Alimentos("Alimentos"),
    Lacteos("Lácteos"),
    Limpieza("Limpieza"),
    Higiene("Higiene"),
}

/** Producto a la venta (los importes van en céntimos para evitar errores de redondeo). */
data class Product(
    val id: String,
    val name: String,
    val unit: String,
    val priceCents: Long,
    val stock: Int,
    val category: ProductCategory,
    val barcode: String,
    val favorite: Boolean,
    val shape: ProductShape,
    val color: Color,
) {
    val lowStock get() = stock in 1..5
    val soldOut get() = stock <= 0
}

data class CartLine(val product: Product, val qty: Int) {
    val totalCents get() = product.priceCents * qty
}

enum class PaymentMethod(val label: String) {
    Efectivo("Efectivo"),
    Transferencia("Transferencia"),
    Tarjeta("Tarjeta"),
    Mixto("Mixto"),
}

/** Venta suspendida para atender a otro cliente. */
data class SuspendedSale(val id: Int, val lines: List<CartLine>, val discountPct: Int) {
    val totalCents get() = lines.sumOf { it.totalCents } * (100 - discountPct) / 100
    val items get() = lines.sumOf { it.qty }
}

/** Resultado de un cobro, para mostrar el comprobante. */
data class CompletedSale(
    val number: Int,
    val lines: List<CartLine>,
    val subtotalCents: Long,
    val discountCents: Long,
    val totalCents: Long,
    val method: PaymentMethod,
    val cashCents: Long?,
    val changeCents: Long?,
)

/** "$1.50" */
fun Long.money(): String {
    val abs = if (this < 0) -this else this
    val sign = if (this < 0) "-" else ""
    return sign + "\$" + (abs / 100) + "." + (abs % 100).toString().padStart(2, '0')
}

/** "12,5" o "12.50" → 1250 céntimos; null si no es un número válido. */
fun parseMoney(text: String): Long? {
    val clean = text.trim().replace(',', '.')
    if (clean.isEmpty()) return null
    val value = clean.toDoubleOrNull() ?: return null
    if (value < 0) return null
    return (value * 100).roundToLong()
}

/** Catálogo de ejemplo hasta que exista la base de datos. */
object MockCatalog {
    val products = listOf(
        Product("p01", "Refresco de cola 1.5 L", "und.", 150, 24, ProductCategory.Bebidas, "7501000001", true, ProductShape.Bottle, Color(0xFFD32F2F)),
        Product("p02", "Agua natural 1 L", "und.", 90, 40, ProductCategory.Bebidas, "7501000002", true, ProductShape.Bottle, Color(0xFF29B6F6)),
        Product("p03", "Jugo de naranja", "und.", 120, 4, ProductCategory.Bebidas, "7501000003", false, ProductShape.Carton, Color(0xFFFF9800)),
        Product("p04", "Cerveza lata", "und.", 110, 36, ProductCategory.Bebidas, "7501000004", true, ProductShape.Can, Color(0xFFFFB300)),
        Product("p05", "Malta lata", "und.", 100, 0, ProductCategory.Bebidas, "7501000005", false, ProductShape.Can, Color(0xFF6D4C41)),
        Product("p06", "Pan de agua", "und.", 80, 60, ProductCategory.Alimentos, "7501000006", true, ProductShape.Bread, Color(0xFFE6A85C)),
        Product("p07", "Arroz 1 kg", "kg", 120, 50, ProductCategory.Alimentos, "7501000007", true, ProductShape.Bag, Color(0xFF43A047)),
        Product("p08", "Azúcar 1 kg", "kg", 95, 18, ProductCategory.Alimentos, "7501000008", false, ProductShape.Bag, Color(0xFF1E88E5)),
        Product("p09", "Habichuelas 500 g", "und.", 140, 3, ProductCategory.Alimentos, "7501000009", false, ProductShape.Bag, Color(0xFFB71C1C)),
        Product("p10", "Aceite 1 L", "und.", 350, 12, ProductCategory.Alimentos, "7501000010", false, ProductShape.Bottle, Color(0xFFFBC02D)),
        Product("p11", "Café molido 250 g", "und.", 275, 9, ProductCategory.Alimentos, "7501000011", true, ProductShape.Jar, Color(0xFF5D4037)),
        Product("p12", "Leche entera 1 L", "und.", 200, 20, ProductCategory.Lacteos, "7501000012", true, ProductShape.Carton, Color(0xFF1565C0)),
        Product("p13", "Huevos (cartón 30)", "cartón", 600, 7, ProductCategory.Lacteos, "7501000013", false, ProductShape.Eggs, Color(0xFFF6E7CF)),
        Product("p14", "Queso de freír 500 g", "und.", 325, 2, ProductCategory.Lacteos, "7501000014", false, ProductShape.Bar, Color(0xFFFFE082)),
        Product("p15", "Detergente 1 kg", "und.", 225, 15, ProductCategory.Limpieza, "7501000015", false, ProductShape.Bag, Color(0xFF00897B)),
        Product("p16", "Cloro 1 L", "und.", 85, 22, ProductCategory.Limpieza, "7501000016", false, ProductShape.Bottle, Color(0xFF26C6DA)),
        Product("p17", "Jabón de baño", "und.", 75, 30, ProductCategory.Higiene, "7501000017", false, ProductShape.Bar, Color(0xFFF48FB1)),
        Product("p18", "Papel higiénico 4 u.", "paq.", 180, 0, ProductCategory.Higiene, "7501000018", false, ProductShape.Roll, Color(0xFF42A5F5)),
        Product("p19", "Pasta dental", "und.", 160, 11, ProductCategory.Higiene, "7501000019", false, ProductShape.Tube, Color(0xFF1E88E5)),
    )
}
