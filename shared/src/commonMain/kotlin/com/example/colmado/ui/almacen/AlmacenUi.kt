package com.example.colmado.ui.almacen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.ProductArtKey
import com.example.colmado.ui.components.ProductArt
import com.example.colmado.ui.components.ProductShape
import com.example.colmado.ui.modules.ModuleTopBar
import com.example.colmado.ui.theme.ColmadoColors

internal val Muted = Color(0xFF6B7A99)
internal val Danger = Color(0xFFD93025)
internal val Success = Color(0xFF1FA34A)
internal val Warning = Color(0xFFE08A00)

/** Estructura de las pantallas de Almacén: barra naranja con «atrás» y contenido con scroll. */
@Composable
internal fun AlmacenScaffold(title: String, onBack: () -> Unit, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        ModuleTopBar(title, ColmadoColors.Orange, onBack)
        Column(
            (if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).fillMaxSize().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
        }
    }
}

/** Chip seleccionable (tipos de documento, ubicaciones, categorías…). */
@Composable
internal fun Choice(text: String, selected: Boolean, accent: Color = ColmadoColors.Orange, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.White else ColmadoColors.NavyText,
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) accent else Color.White)
            .border(BorderStroke(1.dp, if (selected) accent else Color(0xFFD5DFEF)), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChoiceRow(label: String?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        label?.let { Text(it, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** Dibujo del producto: el guardado en el producto o uno según su categoría. */
@Composable
internal fun ProductThumb(imagePath: String?, categoryName: String?, size: Dp = 44.dp) {
    val (shape, color) = productArt(imagePath, categoryName)
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        ProductArt(shape, color, Modifier.size(size * 0.78f))
    }
}

internal fun productArt(imagePath: String?, categoryName: String?): Pair<ProductShape, Color> {
    ProductArtKey.decode(imagePath)?.let { (shape, hex) ->
        val s = ProductShape.entries.firstOrNull { it.name == shape } ?: ProductShape.Bag
        return s to (hex.toLongOrNull(16)?.let { Color(0xFF000000 or it) } ?: ColmadoColors.Orange)
    }
    val shape = when (categoryName?.lowercase()) {
        "bebidas", "bebidas alcohólicas" -> ProductShape.Bottle
        "lácteos" -> ProductShape.Carton
        "limpieza" -> ProductShape.Bottle
        "higiene" -> ProductShape.Bar
        "panadería" -> ProductShape.Bread
        "enlatados" -> ProductShape.Can
        else -> ProductShape.Bag
    }
    return shape to ColmadoColors.Orange
}

/** Formas y colores para elegir el dibujo de un producto. */
internal val artColors = listOf(
    "D32F2F", "F48FB1", "FF9800", "FFB300", "FBC02D", "43A047", "00897B", "26C6DA",
    "29B6F6", "1E88E5", "1565C0", "6D4C41", "5D4037", "E6A85C", "ECEFF1", "424242",
)

/** 12345 → "$123.45" */
internal fun Long.money(): String {
    val abs = if (this < 0) -this else this
    val units = (abs / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return (if (this < 0) "-" else "") + "$" + units + "." + (abs % 100).toString().padStart(2, '0')
}

/** "12,5" o "12.50" → 1250 céntimos; null si no es válido. */
internal fun parseCents(text: String): Long? {
    val clean = text.trim().replace(',', '.')
    if (!Regex("\\d{1,9}(\\.\\d{1,2})?").matches(clean)) return null
    val (int, frac) = clean.split('.').let { it[0] to it.getOrElse(1) { "" } }
    return int.toLong() * 100 + frac.padEnd(2, '0').toLong()
}

/** 1250 → "12.50" (para rellenar un campo editable). */
internal fun Long.centsText(): String = "${this / 100}.${(this % 100).toString().padStart(2, '0')}"

/** Botón para leer un código de barras con la cámara del teléfono (no aparece si no hay cámara). */
@Composable
internal fun ScanButton(prompt: String = "Apunta al código de barras del producto", size: Dp = 56.dp, onCode: (String) -> Unit) {
    val scanner = com.example.colmado.platform.rememberBarcodeScanner { onCode(it); false }
    if (!scanner.available) return
    androidx.compose.foundation.layout.Box(
        Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(ColmadoColors.Blue)
            .clickable { scanner.scan(prompt) },
        contentAlignment = Alignment.Center,
    ) { com.example.colmado.ui.components.BarcodeIcon(Modifier.size(size * 0.5f)) }
}
