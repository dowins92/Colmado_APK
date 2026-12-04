package com.example.colmado.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.colmado.ui.theme.ColmadoColors

/** Iconos ilustrados de los grupos del módulo Almacén. */
enum class AlmacenIcon {
    Boxes, Operations, Clipboard, Truck, Chart, Gear,
    Barcode, BoxIn, BoxOut, Transfer, Audit, PurchaseOrder, Alert,
}

private val Green = Color(0xFF1FA34A)
private val Red = Color(0xFFE0322B)
private val CardboardTop = Color(0xFFF2C98A)
private val ShelfBlue = Color(0xFF2D4BA0)

/** Caja de cartón en perspectiva simple: frente, tapa y lateral. */
private fun DrawScope.cube(v: Virtual, x: Float, y: Float, s: Float) {
    val f = 0.8f * s
    val d = 0.2f * s
    drawPath(v.path(x to y + d, x + d to y, x + s to y, x + f to y + d), CardboardTop)
    drawPath(v.path(x + f to y + d, x + s to y, x + s to y + s - d, x + f to y + s), ColmadoColors.CardboardShade)
    box(v, x, y + d, x + f, y + s, ColmadoColors.Cardboard)
    val cx = x + f / 2f
    box(v, cx - 0.07f * s, y + d, cx + 0.07f * s, y + d + 0.3f * s, ColmadoColors.CardboardTape)
    drawPath(
        v.path(cx - 0.07f * s + d / 2 to y + d / 2, cx + 0.07f * s + d / 2 to y + d / 2, cx + 0.07f * s to y + d, cx - 0.07f * s to y + d),
        ColmadoColors.CardboardTape,
    )
}

private fun DrawScope.arrowBadge(v: Virtual, cx: Float, cy: Float, r: Float, up: Boolean) {
    drawCircle(Color.White, (r + 3f) * v.s, v.p(cx, cy))
    drawCircle(if (up) Green else Red, r * v.s, v.p(cx, cy))
    val st = Stroke(width = r * 0.28f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val k = r * 0.5f
    if (up) {
        drawLine(Color.White, v.p(cx, cy + k), v.p(cx, cy - k), st.width, StrokeCap.Round)
        drawPath(v.path(cx - k * 0.8f to cy - k * 0.1f, cx to cy - k, cx + k * 0.8f to cy - k * 0.1f, close = false), Color.White, style = st)
    } else {
        drawLine(Color.White, v.p(cx, cy - k), v.p(cx, cy + k), st.width, StrokeCap.Round)
        drawPath(v.path(cx - k * 0.8f to cy + k * 0.1f, cx to cy + k, cx + k * 0.8f to cy + k * 0.1f, close = false), Color.White, style = st)
    }
}

@Composable
fun AlmacenGroupIcon(icon: AlmacenIcon, modifier: Modifier = Modifier) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    when (icon) {
        AlmacenIcon.Boxes -> {
            cube(v, 4f, 50f, 46f)
            cube(v, 50f, 50f, 46f)
            cube(v, 27f, 8f, 46f)
        }
        AlmacenIcon.Operations -> {
            cube(v, 4f, 24f, 62f)
            arrowBadge(v, 76f, 30f, 15f, up = true)
            arrowBadge(v, 76f, 72f, 15f, up = false)
        }
        AlmacenIcon.Clipboard -> {
            val navy = ColmadoColors.NavyText
            box(v, 20f, 14f, 80f, 96f, navy, 9f)
            box(v, 27f, 24f, 73f, 89f, Color.White, 3f)
            box(v, 37f, 5f, 63f, 21f, navy, 6f)
            drawCircle(Color.White, 3f * v.s, v.p(50f, 11f))
            val st = Stroke(width = 4f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
            listOf(38f, 56f, 74f).forEach { y ->
                drawPath(v.path(32f to y, 36f to y + 4f, 43f to y - 4f, close = false), ColmadoColors.Blue, style = st)
                drawLine(navy, v.p(49f, y), v.p(67f, y), 4f * v.s, StrokeCap.Round)
            }
        }
        AlmacenIcon.Truck -> {
            box(v, 4f, 24f, 62f, 74f, ColmadoColors.Orange, 5f)
            box(v, 22f, 38f, 44f, 58f, ColmadoColors.Cardboard, 2f)
            box(v, 30f, 38f, 36f, 46f, ColmadoColors.CardboardTape)
            drawPath(v.path(62f to 38f, 82f to 38f, 96f to 56f, 96f to 74f, 62f to 74f), ColmadoColors.Blue)
            drawPath(v.path(67f to 43f, 80f to 43f, 89f to 55f, 67f to 55f), Color(0xFFBFD7FF))
            listOf(24f, 78f).forEach { x ->
                drawCircle(ColmadoColors.NavyText, 11f * v.s, v.p(x, 78f))
                drawCircle(Color.White, 4.5f * v.s, v.p(x, 78f))
            }
        }
        AlmacenIcon.Chart -> {
            box(v, 12f, 62f, 26f, 88f, ColmadoColors.Blue, 2f)
            box(v, 31f, 46f, 45f, 88f, ColmadoColors.Blue, 2f)
            box(v, 50f, 30f, 64f, 88f, ColmadoColors.Blue, 2f)
            box(v, 69f, 10f, 83f, 88f, ColmadoColors.Orange, 2f)
            drawLine(ColmadoColors.NavyText, v.p(6f, 91f), v.p(92f, 91f), 4f * v.s, StrokeCap.Round)
        }
        AlmacenIcon.Gear -> {
            val c = v.p(50f, 50f)
            for (i in 0 until 8) {
                rotate(i * 45f, c) { box(v, 42f, 4f, 58f, 24f, ColmadoColors.Blue, 3f) }
            }
            drawCircle(ColmadoColors.Blue, 33f * v.s, c)
            drawCircle(Color.White, 14f * v.s, c)
        }
        AlmacenIcon.Barcode -> {
            // Etiqueta de producto con código de barras
            drawPath(v.path(30f to 12f, 92f to 12f, 92f to 88f, 30f to 88f, 6f to 50f), ColmadoColors.Orange)
            drawCircle(Color.White, 6f * v.s, v.p(28f, 50f))
            box(v, 40f, 24f, 84f, 76f, Color.White, 4f)
            listOf(45f to 3f, 50f to 2f, 54f to 4f, 60f to 2f, 64f to 3f, 69f to 2f, 73f to 4f, 79f to 2f).forEach { (x, wd) ->
                box(v, x, 30f, x + wd, 64f, ColmadoColors.NavyText)
            }
            box(v, 46f, 67f, 78f, 71f, ColmadoColors.NavyText.copy(alpha = 0.5f), 1f)
        }
        AlmacenIcon.BoxIn -> {
            cube(v, 6f, 28f, 64f)
            arrowBadge(v, 74f, 30f, 18f, up = true)
        }
        AlmacenIcon.BoxOut -> {
            cube(v, 6f, 28f, 64f)
            arrowBadge(v, 74f, 70f, 18f, up = false)
        }
        AlmacenIcon.Transfer -> {
            cube(v, 4f, 6f, 40f)
            cube(v, 56f, 54f, 40f)
            val st = Stroke(width = 6f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(v.path(56f to 26f, 80f to 26f, 80f to 44f, close = false), ColmadoColors.Blue, style = st)
            drawPath(v.path(72f to 36f, 80f to 46f, 88f to 36f, close = false), ColmadoColors.Blue, style = st)
            drawPath(v.path(44f to 74f, 20f to 74f, 20f to 56f, close = false), ColmadoColors.Orange, style = st)
            drawPath(v.path(12f to 64f, 20f to 54f, 28f to 64f, close = false), ColmadoColors.Orange, style = st)
        }
        AlmacenIcon.Audit -> {
            // Historial con lupa
            box(v, 10f, 8f, 66f, 90f, ColmadoColors.NavyText, 7f)
            box(v, 16f, 14f, 60f, 84f, Color.White, 3f)
            listOf(26f, 40f, 54f).forEach { y -> drawLine(Color(0xFFB8C9E6), v.p(22f, y), v.p(54f, y), 4f * v.s, StrokeCap.Round) }
            drawLine(ColmadoColors.OrangeDark, v.p(78f, 78f), v.p(93f, 93f), 9f * v.s, StrokeCap.Round)
            drawCircle(Color.White, 18f * v.s, v.p(64f, 64f))
            drawCircle(ColmadoColors.Blue, 18f * v.s, v.p(64f, 64f), style = Stroke(7f * v.s))
        }
        AlmacenIcon.PurchaseOrder -> {
            // Documento de compra con importe
            drawPath(v.path(16f to 6f, 66f to 6f, 84f to 24f, 84f to 94f, 16f to 94f), Color.White)
            drawPath(v.path(16f to 6f, 66f to 6f, 84f to 24f, 84f to 94f, 16f to 94f), ColmadoColors.NavyText, style = Stroke(5f * v.s, join = StrokeJoin.Round))
            drawPath(v.path(66f to 6f, 66f to 24f, 84f to 24f), ColmadoColors.BackgroundBottom)
            listOf(36f, 50f, 64f).forEach { y -> drawLine(Color(0xFFB8C9E6), v.p(26f, y), v.p(60f, y), 4f * v.s, StrokeCap.Round) }
            drawCircle(Green, 15f * v.s, v.p(70f, 78f))
            drawLine(Color.White, v.p(70f, 69f), v.p(70f, 87f), 3.5f * v.s, StrokeCap.Round)
            drawLine(Color.White, v.p(64f, 74f), v.p(76f, 74f), 3.5f * v.s, StrokeCap.Round)
            drawLine(Color.White, v.p(64f, 82f), v.p(76f, 82f), 3.5f * v.s, StrokeCap.Round)
        }
        AlmacenIcon.Alert -> {
            val tri = v.path(50f to 8f, 94f to 88f, 6f to 88f)
            drawPath(tri, ColmadoColors.Orange)
            drawPath(tri, ColmadoColors.OrangeDark, style = Stroke(6f * v.s, join = StrokeJoin.Round))
            drawLine(Color.White, v.p(50f, 36f), v.p(50f, 62f), 9f * v.s, StrokeCap.Round)
            drawCircle(Color.White, 5.5f * v.s, v.p(50f, 76f))
        }
    }
}

/** Silueta blanca de nave de almacén con cajas, para la cabecera naranja. */
@Composable
fun WarehouseBadge(modifier: Modifier = Modifier, background: Color = ColmadoColors.Orange) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    drawPath(v.path(8f to 38f, 50f to 10f, 92f to 38f, 92f to 92f, 8f to 92f), Color.White)
    box(v, 22f, 46f, 78f, 92f, background, 2f)
    fun whiteBox(l: Float, t: Float, r: Float, b: Float) {
        box(v, l, t, r, b, Color.White, 2f)
        drawLine(background, v.p(l + 4f, (t + b) / 2f), v.p(r - 4f, (t + b) / 2f), 2.5f * v.s)
    }
    whiteBox(36f, 54f, 58f, 70f)
    whiteBox(28f, 73f, 49f, 89f)
    whiteBox(52f, 73f, 73f, 89f)
}

/** Estanterías azules con cajas, decoración de la cabecera de Almacén. */
@Composable
fun ShelvesIllustration(modifier: Modifier = Modifier) = Canvas(modifier) {
    val v = Virtual(this, 160f, 100f)
    listOf(4f, 84f).forEach { x0 ->
        val x1 = x0 + 72f
        listOf(10f, 40f, 70f).forEach { y -> // cajas por nivel
            cube(v, x0 + 8f, y + 4f, 24f)
            cube(v, x0 + 34f, y, 28f)
        }
        listOf(34f, 64f, 96f).forEach { y -> box(v, x0, y, x1, y + 4f, ShelfBlue, 1f) }
        box(v, x0, 4f, x0 + 5f, 100f, ShelfBlue, 1f)
        box(v, x1 - 5f, 4f, x1, 100f, ShelfBlue, 1f)
    }
}

/** Avatar genérico de usuario. */
@Composable
fun PersonIcon(modifier: Modifier = Modifier, color: Color = Color.White) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    drawCircle(color, 17f * v.s, v.p(50f, 36f))
    drawArc(color, 180f, 180f, true, v.p(20f, 60f), Size(60f * v.s, 56f * v.s))
}

@Composable
fun InfoIcon(modifier: Modifier = Modifier, color: Color = Color.White) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    drawCircle(color, 42f * v.s, v.p(50f, 50f), style = Stroke(9f * v.s))
    drawCircle(color, 6.5f * v.s, v.p(50f, 30f))
    drawLine(color, v.p(50f, 45f), v.p(50f, 72f), 10f * v.s, StrokeCap.Round)
}

@Composable
fun PowerIcon(modifier: Modifier = Modifier, color: Color = Color.White) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    drawArc(
        color, -60f, 300f, false, v.p(12f, 14f), Size(76f * v.s, 76f * v.s),
        style = Stroke(10f * v.s, cap = StrokeCap.Round),
    )
    drawLine(color, v.p(50f, 6f), v.p(50f, 46f), 10f * v.s, StrokeCap.Round)
}
