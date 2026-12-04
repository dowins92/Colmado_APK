package com.example.colmado.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.colmado.ui.theme.ColmadoColors
import kotlin.math.min

/**
 * Dibuja en un lienzo virtual de [vw] x [vh] unidades, escalado y centrado dentro del Canvas.
 * Así cada ilustración se describe con coordenadas fijas y se adapta a cualquier tamaño.
 */
internal class Virtual(scope: DrawScope, vw: Float, vh: Float) {
    val s = min(scope.size.width / vw, scope.size.height / vh)
    private val ox = (scope.size.width - vw * s) / 2f
    private val oy = (scope.size.height - vh * s) / 2f
    fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    fun sz(w: Float, h: Float) = Size(w * s, h * s)
    fun r(v: Float) = CornerRadius(v * s, v * s)
}

internal fun DrawScope.box(v: Virtual, l: Float, t: Float, r: Float, b: Float, color: Color, radius: Float = 0f) =
    drawRoundRect(color, v.p(l, t), v.sz(r - l, b - t), v.r(radius))

internal fun Virtual.path(vararg pts: Pair<Float, Float>, close: Boolean = true) = Path().apply {
    pts.forEachIndexed { i, (x, y) -> val o = p(x, y); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
    if (close) close()
}

/** Toldo a rayas naranja/blanco del logotipo. */
@Composable
fun Awning(modifier: Modifier = Modifier) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val stripes = 7
    val top = h * 0.16f
    val scallop = (w / stripes) / 2f
    val bottom = h - scallop
    for (i in 0 until stripes) {
        val tl = w * 0.07f + i * (w * 0.86f / stripes)
        val tr = w * 0.07f + (i + 1) * (w * 0.86f / stripes)
        val bl = i * (w / stripes)
        val br = (i + 1) * (w / stripes)
        val path = Path().apply {
            moveTo(tl, top); lineTo(tr, top); lineTo(br, bottom)
            quadraticTo((bl + br) / 2f, bottom + scallop * 2f, bl, bottom)
            close()
        }
        drawPath(path, if (i % 2 == 0) ColmadoColors.Orange else Color.White)
    }
    drawRoundRect(
        ColmadoColors.OrangeDark,
        topLeft = Offset(w * 0.04f, 0f),
        size = Size(w * 0.92f, top * 1.3f),
        cornerRadius = CornerRadius(top, top),
    )
}

/** Carrito con líneas de velocidad, junto al nombre de la marca. */
@Composable
fun SpeedCart(modifier: Modifier = Modifier, speedLines: Boolean = true) = Canvas(modifier) {
    val w = if (speedLines) size.width * 0.78f else size.width
    val h = size.height
    val stroke = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val basket = Path().apply {
        moveTo(0f, h * 0.1f); lineTo(w * 0.18f, h * 0.1f)
        lineTo(w * 0.3f, h * 0.65f); lineTo(w * 0.88f, h * 0.65f)
        lineTo(w * 0.98f, h * 0.24f); lineTo(w * 0.22f, h * 0.24f)
        moveTo(w * 0.3f, h * 0.65f); lineTo(w * 0.33f, h * 0.78f); lineTo(w * 0.86f, h * 0.78f)
        moveTo(w * 0.5f, h * 0.24f); lineTo(w * 0.52f, h * 0.65f)
        moveTo(w * 0.74f, h * 0.24f); lineTo(w * 0.72f, h * 0.65f)
        moveTo(w * 0.26f, h * 0.45f); lineTo(w * 0.93f, h * 0.45f)
    }
    drawPath(basket, Color.White, style = stroke)
    drawCircle(Color.White, h * 0.07f, Offset(w * 0.4f, h * 0.9f), style = stroke)
    drawCircle(Color.White, h * 0.07f, Offset(w * 0.8f, h * 0.9f), style = stroke)
    if (!speedLines) return@Canvas
    val lineX = size.width * 0.82f
    listOf(0.32f to 1f, 0.46f to 0.8f, 0.6f to 0.55f).forEach { (y, len) ->
        drawLine(
            ColmadoColors.Orange,
            Offset(lineX + (size.width - lineX) * (1 - len), h * y),
            Offset(size.width, h * y),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/** Trazo curvo naranja usado como subrayado. */
@Composable
fun Swoosh(modifier: Modifier = Modifier, color: Color = ColmadoColors.Orange) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(0f, h * 0.95f)
        quadraticTo(w * 0.5f, -h * 0.25f, w, h * 0.55f)
        quadraticTo(w * 0.5f, h * 0.35f, 0f, h * 0.95f)
        close()
    }
    drawPath(path, color)
}

/** Ilustración de punto de venta: terminal con pantalla, caja e impresora de tickets. */
@Composable
fun PosIllustration(modifier: Modifier = Modifier) = Canvas(modifier) {
    val v = Virtual(this, 200f, 120f)
    // Caja registradora
    box(v, 18f, 80f, 130f, 118f, ColmadoColors.Ink, 6f)
    box(v, 18f, 74f, 130f, 86f, ColmadoColors.InkLight, 4f)
    for (i in 0 until 4) box(v, 30f + i * 12f, 96f, 38f + i * 12f, 100f, ColmadoColors.InkLight, 1f)
    box(v, 92f, 96f, 120f, 100f, ColmadoColors.InkLight, 1f)
    // Soporte y pantalla
    drawPath(v.path(66f to 74f, 84f to 74f, 80f to 58f, 70f to 58f), ColmadoColors.Ink)
    box(v, 34f, 8f, 116f, 62f, ColmadoColors.Ink, 9f)
    box(v, 41f, 15f, 109f, 55f, ColmadoColors.BlueLight, 4f)
    // Carrito en pantalla
    val st = Stroke(width = 3f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(
        v.path(58f to 24f, 64f to 24f, 68f to 42f, 88f to 42f, 92f to 29f, 65f to 29f, close = false),
        Color.White, style = st,
    )
    drawLine(Color.White, v.p(67f, 36f), v.p(90f, 36f), 2.4f * v.s)
    drawCircle(Color.White, 2.6f * v.s, v.p(71f, 48f))
    drawCircle(Color.White, 2.6f * v.s, v.p(86f, 48f))
    // Impresora de tickets
    drawPath(v.path(146f to 88f, 148f to 58f, 176f to 56f, 174f to 88f), Color.White)
    drawLine(Color(0xFFB8C4D8), v.p(153f, 66f), v.p(170f, 65f), 2f * v.s)
    drawLine(Color(0xFFB8C4D8), v.p(153f, 73f), v.p(167f, 72f), 2f * v.s)
    box(v, 136f, 84f, 188f, 118f, ColmadoColors.Ink, 6f)
    box(v, 140f, 84f, 184f, 91f, ColmadoColors.InkLight, 2f)
}

/** Ilustración de almacén: estantería con cajas y portapapeles de inventario. */
@Composable
fun WarehouseIllustration(modifier: Modifier = Modifier) = Canvas(modifier) {
    val v = Virtual(this, 200f, 120f)
    val post = ColmadoColors.NavyText
    // Cajas
    fun cardboard(l: Float, t: Float, r: Float, b: Float) {
        box(v, l, t, r, b, ColmadoColors.Cardboard, 2f)
        box(v, l, t, r, t + (b - t) * 0.22f, ColmadoColors.CardboardShade, 2f)
        val cx = (l + r) / 2f
        box(v, cx - 4f, t, cx + 4f, t + (b - t) * 0.45f, ColmadoColors.CardboardTape)
        box(v, r - 12f, b - 9f, r - 4f, b - 4f, Color.White.copy(alpha = 0.7f), 1f)
    }
    cardboard(28f, 22f, 68f, 52f)
    cardboard(70f, 14f, 118f, 52f)
    cardboard(28f, 68f, 72f, 104f)
    cardboard(74f, 74f, 118f, 104f)
    // Estructura de la estantería
    box(v, 16f, 6f, 23f, 118f, post, 2f)
    box(v, 123f, 6f, 130f, 118f, post, 2f)
    box(v, 12f, 52f, 134f, 59f, ColmadoColors.OrangeDark, 2f)
    box(v, 12f, 104f, 134f, 111f, ColmadoColors.OrangeDark, 2f)
    // Portapapeles con checklist
    box(v, 138f, 30f, 194f, 114f, post, 7f)
    box(v, 144f, 39f, 188f, 108f, Color.White, 3f)
    box(v, 155f, 23f, 177f, 37f, post, 5f)
    drawCircle(Color.White, 2.5f * v.s, v.p(166f, 28f))
    val st = Stroke(width = 3.2f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    listOf(54f, 72f, 90f).forEach { y ->
        drawPath(v.path(149f to y, 153f to y + 4f, 160f to y - 4f, close = false), ColmadoColors.Blue, style = st)
        drawLine(Color(0xFFB8C9E6), v.p(165f, y), v.p(183f, y), 3f * v.s, StrokeCap.Round)
    }
}

/** Silueta de ciudad con palmeras y capitolio, más las olas del pie de pantalla. */
@Composable
fun SkylineFooter(modifier: Modifier = Modifier, waves: Boolean = true) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val ground = if (waves) h * 0.86f else h
    val far = ColmadoColors.Skyline.copy(alpha = 0.45f)
    val near = ColmadoColors.Skyline.copy(alpha = 0.7f)
    val window = Color.White.copy(alpha = 0.45f)

    // Edificios (x inicial, ancho, alto) en fracciones del ancho / alto
    val buildings = listOf(
        Triple(0.00f, 0.10f, 0.30f), Triple(0.09f, 0.08f, 0.42f), Triple(0.22f, 0.09f, 0.34f),
        Triple(0.30f, 0.07f, 0.24f), Triple(0.40f, 0.10f, 0.36f), Triple(0.52f, 0.08f, 0.28f),
        Triple(0.60f, 0.09f, 0.40f), Triple(0.70f, 0.07f, 0.30f),
    )
    buildings.forEachIndexed { i, (x, bw, bh) ->
        val left = x * w
        val width = bw * w
        val top = ground - bh * h
        drawRect(if (i % 2 == 0) far else near, Offset(left, top), Size(width, ground - top))
        val cols = 2
        val rows = ((ground - top) / (h * 0.11f)).toInt()
        for (r in 0 until rows) for (c in 0 until cols) {
            val ww = width * 0.22f
            drawRect(
                window,
                Offset(left + width * (0.18f + c * 0.42f), top + h * 0.05f + r * h * 0.11f),
                Size(ww, h * 0.05f),
            )
        }
    }

    // Capitolio
    val cx = w * 0.88f
    val baseW = w * 0.18f
    drawRect(near, Offset(cx - baseW / 2, ground - h * 0.28f), Size(baseW, h * 0.28f))
    for (i in 0 until 6) {
        drawRect(window, Offset(cx - baseW / 2 + baseW * (0.08f + i * 0.15f), ground - h * 0.24f), Size(baseW * 0.06f, h * 0.2f))
    }
    drawRect(near, Offset(cx - baseW * 0.32f, ground - h * 0.38f), Size(baseW * 0.64f, h * 0.1f))
    drawArc(near, 180f, 180f, true, Offset(cx - baseW * 0.3f, ground - h * 0.6f), Size(baseW * 0.6f, h * 0.44f))
    drawRect(near, Offset(cx - w * 0.008f, ground - h * 0.7f), Size(w * 0.016f, h * 0.12f))

    // Palmeras
    fun palm(x: Float, height: Float) {
        val topPt = Offset(x + w * 0.02f, ground - height)
        val trunk = Path().apply {
            moveTo(x, ground)
            quadraticTo(x + w * 0.03f, ground - height * 0.5f, topPt.x, topPt.y)
        }
        drawPath(trunk, near, style = Stroke(width = w * 0.014f, cap = StrokeCap.Round))
        // Hojas: arcos gruesos que caen desde la copa
        val leaf = minOf(w * 0.09f, h * 0.4f)
        val leaves = listOf(-1f to 0.55f, -0.9f to -0.05f, -0.2f to -0.6f, 0.35f to -0.55f, 0.95f to 0f, 1f to 0.6f)
        leaves.forEach { (dx, dy) ->
            val end = Offset(topPt.x + dx * leaf, topPt.y + dy * leaf)
            val vx = end.x - topPt.x
            val vy = end.y - topPt.y
            // Normal hacia arriba respecto a la dirección de la hoja
            val (nx, ny) = if (vx >= 0) (vy to -vx) else (-vy to vx)
            val mx = (topPt.x + end.x) / 2f
            val my = (topPt.y + end.y) / 2f
            val path = Path().apply {
                moveTo(topPt.x, topPt.y)
                quadraticTo(mx + nx * 0.55f, my + ny * 0.55f, end.x, end.y)
                quadraticTo(mx + nx * 0.15f, my + ny * 0.15f, topPt.x, topPt.y)
                close()
            }
            drawPath(path, near)
        }
    }
    palm(w * 0.05f, h * 0.62f)
    palm(w * 0.17f, h * 0.48f)

    if (!waves) return@Canvas
    // Olas inferiores: naranja y azul marino
    val orange = Path().apply {
        moveTo(0f, ground)
        quadraticTo(w * 0.5f, h * 0.98f, w, h * 0.80f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(orange, ColmadoColors.Orange)
    val navy = Path().apply {
        moveTo(0f, h * 0.92f)
        quadraticTo(w * 0.55f, h * 1.02f, w, h * 0.87f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(navy, ColmadoColors.Navy)
}

/** Flecha "siguiente" / "atrás". */
@Composable
fun Chevron(modifier: Modifier = Modifier, color: Color = Color.White, pointsLeft: Boolean = false) =
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            if (pointsLeft) {
                moveTo(w * 0.62f, h * 0.2f); lineTo(w * 0.3f, h * 0.5f); lineTo(w * 0.62f, h * 0.8f)
            } else {
                moveTo(w * 0.38f, h * 0.2f); lineTo(w * 0.7f, h * 0.5f); lineTo(w * 0.38f, h * 0.8f)
            }
        }
        drawPath(path, color, style = Stroke(width = w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
