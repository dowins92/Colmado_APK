package com.example.colmado.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate

/** Forma genérica del producto mientras no haya fotografía. */
enum class ProductShape { Bottle, Can, Bread, Bag, Carton, Eggs, Jar, Bar, Roll, Tube }

private fun Color.darker(f: Float = 0.75f) = Color(red * f, green * f, blue * f, alpha)
private fun Color.lighter(f: Float = 0.45f) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)

/** Dibujo del producto (sustituto de la fotografía). */
@Composable
fun ProductArt(shape: ProductShape, color: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    val v = Virtual(this, 100f, 100f)
    val white = Color.White
    when (shape) {
        ProductShape.Bottle -> {
            box(v, 42f, 4f, 58f, 14f, color.darker(0.6f), 2f)
            drawPath(v.path(44f to 14f, 56f to 14f, 60f to 28f, 40f to 28f), color.lighter(0.3f))
            box(v, 32f, 26f, 68f, 96f, color, 10f)
            box(v, 32f, 50f, 68f, 72f, white, 0f)
            box(v, 38f, 57f, 62f, 65f, color.lighter(0.2f), 2f)
            box(v, 36f, 30f, 41f, 46f, white.copy(alpha = 0.35f), 2f)
        }
        ProductShape.Can -> {
            box(v, 30f, 12f, 70f, 94f, color, 8f)
            box(v, 31f, 8f, 69f, 18f, Color(0xFFC9D1DC), 5f)
            box(v, 30f, 44f, 70f, 62f, white.copy(alpha = 0.85f))
            box(v, 36f, 50f, 64f, 56f, color.darker(), 2f)
            box(v, 35f, 22f, 40f, 40f, white.copy(alpha = 0.3f), 2f)
        }
        ProductShape.Bread -> {
            box(v, 10f, 44f, 90f, 86f, Color(0xFFCF8A3E), 20f)
            drawOval(Color(0xFFE6A85C), v.p(14f, 24f), androidx.compose.ui.geometry.Size(72f * v.s, 44f * v.s))
            listOf(30f, 48f, 66f).forEach { x ->
                drawLine(Color(0xFFF5CF94), v.p(x - 5f, 36f), v.p(x + 5f, 52f), 4f * v.s, StrokeCap.Round)
            }
        }
        ProductShape.Bag -> {
            drawPath(v.path(24f to 18f, 76f to 18f, 82f to 94f, 18f to 94f), color)
            box(v, 22f, 10f, 78f, 22f, color.darker(), 3f)
            listOf(28f, 38f, 48f, 58f, 68f).forEach { x -> drawLine(color.darker(0.6f), v.p(x, 11f), v.p(x, 21f), 2f * v.s) }
            drawOval(white, v.p(30f, 44f), androidx.compose.ui.geometry.Size(40f * v.s, 30f * v.s))
            box(v, 38f, 55f, 62f, 63f, color.darker(), 2f)
        }
        ProductShape.Carton -> {
            drawPath(v.path(28f to 30f, 36f to 12f, 64f to 12f, 72f to 30f), Color(0xFFE6ECF5))
            box(v, 40f, 6f, 60f, 13f, Color(0xFFE6ECF5), 1f)
            box(v, 28f, 30f, 72f, 96f, white)
            box(v, 28f, 56f, 72f, 96f, color)
            drawCircle(white, 8f * v.s, v.p(50f, 72f))
            drawLine(Color(0xFFC9D1DC), v.p(28f, 30f), v.p(72f, 30f), 2f * v.s)
        }
        ProductShape.Eggs -> {
            listOf(28f, 50f, 72f).forEach { x ->
                drawOval(Color(0xFFF6E7CF), v.p(x - 11f, 30f), androidx.compose.ui.geometry.Size(22f * v.s, 30f * v.s))
            }
            box(v, 8f, 50f, 92f, 88f, Color(0xFFBFA27A), 8f)
            listOf(28f, 50f, 72f).forEach { x -> drawCircle(Color(0xFFA88B63), 6f * v.s, v.p(x, 70f)) }
        }
        ProductShape.Jar -> {
            box(v, 30f, 10f, 70f, 24f, color.darker(0.55f), 4f)
            box(v, 26f, 22f, 74f, 94f, color, 12f)
            box(v, 26f, 44f, 74f, 72f, white)
            box(v, 34f, 52f, 66f, 64f, color.lighter(0.2f), 2f)
        }
        ProductShape.Bar -> {
            box(v, 12f, 34f, 88f, 82f, color, 20f)
            box(v, 22f, 44f, 78f, 72f, color.lighter(0.35f), 14f)
            listOf(Triple(30f, 26f, 6f), Triple(44f, 18f, 4f), Triple(60f, 24f, 5f)).forEach { (x, y, r) ->
                drawCircle(Color(0xFFBFE3FF), r * v.s, v.p(x, y))
            }
        }
        ProductShape.Roll -> {
            listOf(26f, 62f).forEach { cx ->
                box(v, cx - 18f, 26f, cx + 18f, 90f, white, 4f)
                drawOval(Color(0xFFE6ECF5), v.p(cx - 18f, 18f), androidx.compose.ui.geometry.Size(36f * v.s, 16f * v.s))
                drawOval(Color(0xFFB0B8C4), v.p(cx - 6f, 22f), androidx.compose.ui.geometry.Size(12f * v.s, 8f * v.s))
                box(v, cx - 18f, 60f, cx + 18f, 66f, color, 0f)
            }
        }
        ProductShape.Tube -> {
            rotate(-25f, v.p(50f, 50f)) {
                box(v, 8f, 38f, 74f, 62f, white, 6f)
                box(v, 8f, 38f, 74f, 46f, color, 4f)
                box(v, 20f, 50f, 60f, 56f, color.lighter(0.3f), 2f)
                box(v, 74f, 42f, 90f, 58f, color, 3f)
            }
        }
    }
}
