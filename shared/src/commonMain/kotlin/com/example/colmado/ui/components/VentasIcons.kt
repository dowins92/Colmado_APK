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
import com.example.colmado.ui.theme.ColmadoColors

/** Iconos ilustrados de los submódulos de Ventas. */
enum class VentasIcon { Mostrador, Received, Receipts, History, Returns, Clients, CashClose, Reports, Almacen }

private val Green = Color(0xFF1FA34A)
private val Gold = Color(0xFFF4B400)

private fun DrawScope.person(v: Virtual, cx: Float, top: Float, scale: Float, color: Color) {
    drawCircle(color, 13f * scale * v.s, v.p(cx, top + 13f * scale))
    drawArc(
        color, 180f, 180f, true,
        v.p(cx - 22f * scale, top + 30f * scale),
        Size(44f * scale * v.s, 40f * scale * v.s),
    )
}

@Composable
fun VentasIconArt(icon: VentasIcon, modifier: Modifier = Modifier) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    val navy = ColmadoColors.NavyText
    when (icon) {
        VentasIcon.Mostrador -> {
            box(v, 22f, 8f, 78f, 50f, navy, 7f)
            box(v, 27f, 13f, 73f, 45f, ColmadoColors.BlueLight, 3f)
            val st = Stroke(width = 3.5f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(v.path(38f to 20f, 42f to 20f, 45f to 34f, 60f to 34f, 63f to 24f, 43f to 24f, close = false), Color.White, style = st)
            drawCircle(Color.White, 2.2f * v.s, v.p(48f, 39f))
            drawCircle(Color.White, 2.2f * v.s, v.p(58f, 39f))
            drawPath(v.path(44f to 50f, 56f to 50f, 59f to 60f, 41f to 60f), navy)
            box(v, 6f, 60f, 94f, 92f, navy, 6f)
            box(v, 6f, 60f, 94f, 68f, ColmadoColors.InkLight, 4f)
            box(v, 30f, 78f, 70f, 84f, ColmadoColors.InkLight, 2f)
        }
        VentasIcon.Receipts -> {
            fun receipt(l: Float, t: Float, color: Color) {
                val r = l + 46f
                val b = t + 66f
                val zig = mutableListOf(l to t, r to t, r to b)
                var x = r
                var down = true
                while (x > l) { x -= 6f; zig += x.coerceAtLeast(l) to (if (down) b - 5f else b); down = !down }
                drawPath(v.path(*zig.toTypedArray()), color)
            }
            receipt(38f, 6f, Color(0xFFBFD3F2))
            receipt(16f, 18f, Color.White)
            drawPath(
                v.path(16f to 18f, 62f to 18f, 62f to 84f, 16f to 84f),
                navy, style = Stroke(3f * v.s, join = StrokeJoin.Round),
            )
            listOf(32f, 44f, 56f).forEach { y -> drawLine(Color(0xFFB8C9E6), v.p(24f, y), v.p(54f, y), 4f * v.s, StrokeCap.Round) }
            drawCircle(Green, 15f * v.s, v.p(72f, 76f))
            drawLine(Color.White, v.p(72f, 67f), v.p(72f, 85f), 3.5f * v.s, StrokeCap.Round)
            drawPath(
                v.path(77f to 71f, 69f to 71f, 69f to 76f, 75f to 76f, 75f to 81f, 67f to 81f, close = false),
                Color.White, style = Stroke(3f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        VentasIcon.Returns -> {
            // Caja con flecha circular de devolución
            drawPath(v.path(8f to 40f, 20f to 26f, 64f to 26f, 52f to 40f), Color(0xFFF2C98A))
            drawPath(v.path(52f to 40f, 64f to 26f, 64f to 78f, 52f to 92f), ColmadoColors.CardboardShade)
            box(v, 8f, 40f, 52f, 92f, ColmadoColors.Cardboard)
            box(v, 26f, 40f, 34f, 56f, ColmadoColors.CardboardTape)
            drawCircle(Color.White, 22f * v.s, v.p(72f, 34f))
            drawCircle(ColmadoColors.Blue, 19f * v.s, v.p(72f, 34f))
            drawArc(
                Color.White, 200f, 250f, false, v.p(61f, 23f), Size(22f * v.s, 22f * v.s),
                style = Stroke(4.5f * v.s, cap = StrokeCap.Round),
            )
            drawPath(v.path(57f to 26f, 63f to 35f, 68f to 26f), Color.White)
        }
        VentasIcon.Clients -> {
            person(v, 64f, 10f, 0.95f, Color(0xFF8DB4F0))
            person(v, 40f, 22f, 1.15f, ColmadoColors.Blue)
        }
        VentasIcon.CashClose -> {
            // Caja registradora con cajón abierto: billetes y monedas
            box(v, 10f, 14f, 90f, 54f, navy, 7f)
            box(v, 18f, 22f, 52f, 40f, ColmadoColors.BlueLight, 3f)
            listOf(60f, 70f, 80f).forEach { x ->
                listOf(24f, 34f, 44f).forEach { y -> box(v, x - 3f, y - 3f, x + 3f, y + 3f, ColmadoColors.InkLight, 1f) }
            }
            box(v, 4f, 58f, 96f, 92f, ColmadoColors.InkLight, 6f)
            box(v, 12f, 62f, 88f, 80f, Color(0xFF3A4670), 3f)
            box(v, 16f, 64f, 44f, 78f, Green, 2f)
            box(v, 20f, 66f, 48f, 80f, Color(0xFF2DBE5C), 2f)
            drawCircle(Gold, 7f * v.s, v.p(62f, 72f))
            drawCircle(Gold, 7f * v.s, v.p(76f, 70f))
            drawCircle(Color(0xFFFFD54F), 4f * v.s, v.p(62f, 72f))
            box(v, 40f, 84f, 60f, 88f, ColmadoColors.Background, 2f)
        }
        VentasIcon.History -> {
            // Hoja con las líneas de un producto y una lupa encima
            box(v, 14f, 8f, 66f, 86f, Color.White, 6f)
            drawPath(v.path(14f to 8f, 66f to 8f, 66f to 86f, 14f to 86f), navy, style = Stroke(3f * v.s, join = StrokeJoin.Round))
            listOf(24f, 36f, 48f, 60f).forEachIndexed { i, y ->
                drawLine(if (i == 0) ColmadoColors.Blue else Color(0xFFB8C9E6), v.p(22f, y), v.p(if (i == 0) 52f else 58f, y), 5f * v.s, StrokeCap.Round)
            }
            drawCircle(Color.White, 17f * v.s, v.p(64f, 64f))
            drawCircle(ColmadoColors.Orange, 17f * v.s, v.p(64f, 64f), style = Stroke(6f * v.s))
            drawLine(ColmadoColors.Orange, v.p(76f, 76f), v.p(90f, 90f), 8f * v.s, StrokeCap.Round)
        }
        VentasIcon.Reports -> {
            box(v, 12f, 62f, 26f, 88f, ColmadoColors.Orange, 2f)
            box(v, 31f, 46f, 45f, 88f, ColmadoColors.Blue, 2f)
            box(v, 50f, 54f, 64f, 88f, ColmadoColors.Blue, 2f)
            box(v, 69f, 20f, 83f, 88f, ColmadoColors.Blue, 2f)
            drawPath(
                v.path(14f to 44f, 36f to 28f, 54f to 38f, 84f to 8f, close = false),
                Green, style = Stroke(5f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawLine(navy, v.p(6f, 91f), v.p(92f, 91f), 4f * v.s, StrokeCap.Round)
        }
        VentasIcon.Received -> {
            // Caja de cartón que llega al área, con la flecha verde de «recibido»
            box(v, 14f, 50f, 86f, 94f, ColmadoColors.Cardboard, 4f)
            drawPath(v.path(14f to 50f, 24f to 38f, 76f to 38f, 86f to 50f), ColmadoColors.CardboardShade)
            box(v, 44f, 50f, 56f, 66f, ColmadoColors.CardboardTape)
            drawCircle(Color.White, 25f * v.s, v.p(50f, 26f))
            drawCircle(Green, 21f * v.s, v.p(50f, 26f))
            val st = Stroke(width = 6f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawLine(Color.White, v.p(50f, 14f), v.p(50f, 36f), st.width, StrokeCap.Round)
            drawPath(v.path(40f to 27f, 50f to 37f, 60f to 27f, close = false), Color.White, style = st)
        }
        VentasIcon.Almacen -> {
            drawPath(v.path(6f to 40f, 50f to 10f, 94f to 40f, 94f to 94f, 6f to 94f), ColmadoColors.Orange)
            box(v, 22f, 48f, 78f, 94f, Color.White, 2f)
            listOf(Triple(32f, 58f, 52f), Triple(26f, 76f, 48f), Triple(50f, 76f, 72f)).forEach { (l, t, r) ->
                box(v, l, t, r, t + 16f, ColmadoColors.Cardboard, 2f)
                box(v, (l + r) / 2 - 2.5f, t, (l + r) / 2 + 2.5f, t + 7f, ColmadoColors.CardboardTape)
            }
        }
    }
}

/** Lupa para buscadores. */
@Composable
fun SearchIcon(modifier: Modifier = Modifier, color: Color = ColmadoColors.NavyText) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    drawCircle(color, 30f * v.s, v.p(42f, 42f), style = Stroke(10f * v.s))
    drawLine(color, v.p(64f, 64f), v.p(88f, 88f), 12f * v.s, StrokeCap.Round)
}

/** Escáner de código de barras. */
@Composable
fun BarcodeIcon(modifier: Modifier = Modifier, color: Color = Color.White) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    val st = Stroke(8f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    listOf(
        listOf(8f to 30f, 8f to 8f, 30f to 8f), listOf(70f to 8f, 92f to 8f, 92f to 30f),
        listOf(92f to 70f, 92f to 92f, 70f to 92f), listOf(30f to 92f, 8f to 92f, 8f to 70f),
    ).forEach { drawPath(v.path(*it.toTypedArray(), close = false), color, style = st) }
    listOf(26f to 5f, 36f to 3f, 44f to 7f, 55f to 3f, 62f to 5f, 71f to 3f).forEach { (x, w) ->
        box(v, x, 26f, x + w, 74f, color)
    }
}

/** Papelera para eliminar líneas. */
@Composable
fun TrashIcon(modifier: Modifier = Modifier, color: Color = Color(0xFFD93025)) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    val st = Stroke(8f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawLine(color, v.p(14f, 24f), v.p(86f, 24f), 8f * v.s, StrokeCap.Round)
    drawPath(v.path(38f to 24f, 40f to 12f, 60f to 12f, 62f to 24f, close = false), color, style = st)
    drawPath(v.path(22f to 32f, 28f to 90f, 72f to 90f, 78f to 32f, close = false), color, style = st)
    drawLine(color, v.p(42f, 42f), v.p(43f, 76f), 7f * v.s, StrokeCap.Round)
    drawLine(color, v.p(58f, 42f), v.p(57f, 76f), 7f * v.s, StrokeCap.Round)
}

/** Carrito de compra en trazo, para barras y estados vacíos. */
@Composable
fun CartIcon(modifier: Modifier = Modifier, color: Color = Color.White) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    val st = Stroke(8f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(v.path(4f to 14f, 18f to 14f, 30f to 66f, 80f to 66f, 92f to 28f, 22f to 28f, close = false), color, style = st)
    drawCircle(color, 7f * v.s, v.p(36f, 84f))
    drawCircle(color, 7f * v.s, v.p(74f, 84f))
}

/** Reloj para ventas en espera. */
@Composable
fun ClockIcon(modifier: Modifier = Modifier, color: Color = Color.White) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    drawCircle(color, 40f * v.s, v.p(50f, 50f), style = Stroke(9f * v.s))
    drawPath(
        v.path(50f to 24f, 50f to 52f, 68f to 62f, close = false),
        color, style = Stroke(8f * v.s, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}
