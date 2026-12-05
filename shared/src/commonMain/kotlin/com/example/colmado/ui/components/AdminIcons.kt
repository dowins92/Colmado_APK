package com.example.colmado.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.colmado.ui.theme.ColmadoColors

/** Iconos de las secciones de Administración. */
enum class AdminIcon { Users, Sync, Currency, Tax, Areas, License, Audit, WarehouseConfig, Backup, Reset }

private val Green = Color(0xFF1FA34A)
private val Gold = Color(0xFFF4B400)

@Composable
fun AdminIconArt(icon: AdminIcon, modifier: Modifier = Modifier) {
    when (icon) {
        AdminIcon.Users -> VentasIconArt(VentasIcon.Clients, modifier)
        AdminIcon.Areas -> VentasIconArt(VentasIcon.Almacen, modifier)
        AdminIcon.Sync -> AlmacenGroupIcon(AlmacenIcon.Transfer, modifier)
        AdminIcon.Audit -> AlmacenGroupIcon(AlmacenIcon.Audit, modifier)
        AdminIcon.WarehouseConfig -> AlmacenGroupIcon(AlmacenIcon.Gear, modifier)
        AdminIcon.Backup -> AlmacenGroupIcon(AlmacenIcon.BoxIn, modifier)
        AdminIcon.Reset -> AlmacenGroupIcon(AlmacenIcon.Alert, modifier)
        AdminIcon.Currency -> CurrencyArt(modifier)
        AdminIcon.Tax -> TaxArt(modifier)
        AdminIcon.License -> LicenseArt(modifier)
    }
}

/** Billete y monedas con flechas de cambio. */
@Composable
private fun CurrencyArt(modifier: Modifier) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    box(v, 6f, 22f, 70f, 62f, Green, 6f)
    box(v, 12f, 28f, 64f, 56f, Color(0xFF2DBE5C), 4f)
    drawCircle(Color.White, 10f * v.s, v.p(38f, 42f))
    drawCircle(Green, 6f * v.s, v.p(38f, 42f))
    drawCircle(Color(0xFFE0A100), 18f * v.s, v.p(72f, 70f))
    drawCircle(Gold, 15f * v.s, v.p(72f, 70f))
    drawCircle(Color(0xFFE0A100), 8f * v.s, v.p(72f, 70f), style = Stroke(2.5f * v.s))
    val st = Stroke(5f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(v.path(14f to 80f, 34f to 80f, close = false), ColmadoColors.Blue, style = st)
    drawPath(v.path(28f to 74f, 34f to 80f, 28f to 86f, close = false), ColmadoColors.Blue, style = st)
    drawPath(v.path(44f to 12f, 24f to 12f, close = false), ColmadoColors.Orange, style = st)
    drawPath(v.path(30f to 6f, 24f to 12f, 30f to 18f, close = false), ColmadoColors.Orange, style = st)
}

/** Recibo con una insignia de porcentaje. */
@Composable
private fun TaxArt(modifier: Modifier) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    val navy = ColmadoColors.NavyText
    drawPath(v.path(14f to 8f, 66f to 8f, 66f to 90f, 58f to 84f, 50f to 90f, 42f to 84f, 34f to 90f, 26f to 84f, 14f to 90f), Color.White)
    drawPath(
        v.path(14f to 8f, 66f to 8f, 66f to 90f, 58f to 84f, 50f to 90f, 42f to 84f, 34f to 90f, 26f to 84f, 14f to 90f),
        navy, style = Stroke(4f * v.s, join = StrokeJoin.Round),
    )
    listOf(24f, 36f, 48f).forEach { y -> drawLine(Color(0xFFB8C9E6), v.p(22f, y), v.p(56f, y), 4f * v.s, StrokeCap.Round) }
    drawCircle(ColmadoColors.Orange, 20f * v.s, v.p(72f, 70f))
    drawCircle(Color.White, 4f * v.s, v.p(65f, 63f))
    drawCircle(Color.White, 4f * v.s, v.p(79f, 77f))
    drawLine(Color.White, v.p(80f, 60f), v.p(64f, 80f), 4.5f * v.s, StrokeCap.Round)
}

/** Certificado con sello y llave: la licencia. */
@Composable
private fun LicenseArt(modifier: Modifier) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    val navy = ColmadoColors.NavyText
    box(v, 8f, 14f, 80f, 70f, Color.White, 6f)
    drawRoundRect(navy, v.p(8f, 14f), androidx.compose.ui.geometry.Size(72f * v.s, 56f * v.s), v.r(6f), style = Stroke(4f * v.s))
    listOf(28f, 40f).forEach { y -> drawLine(Color(0xFFB8C9E6), v.p(18f, y), v.p(60f, y), 4f * v.s, StrokeCap.Round) }
    drawPath(v.path(60f to 62f, 56f to 90f, 66f to 82f, 76f to 90f, 72f to 62f), ColmadoColors.Orange)
    drawCircle(Gold, 14f * v.s, v.p(66f, 58f))
    drawCircle(Color(0xFFE0A100), 9f * v.s, v.p(66f, 58f), style = Stroke(2.5f * v.s))
}

/** Ilustración del módulo: usuarios, monedas y ajustes. */
@Composable
fun AdminIllustration(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy((-6).dp), verticalAlignment = Alignment.CenterVertically) {
        VentasIconArt(VentasIcon.Clients, Modifier.size(44.dp))
        CurrencyArt(Modifier.size(40.dp))
        AlmacenGroupIcon(AlmacenIcon.Gear, Modifier.size(36.dp))
    }
}
