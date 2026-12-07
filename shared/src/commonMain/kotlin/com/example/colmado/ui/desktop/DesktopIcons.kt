package com.example.colmado.ui.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/**
 * Iconos de línea de la versión de escritorio: un solo estilo (trazo redondeado sobre una
 * cuadrícula de 24) para el menú, la barra superior y el Inicio.
 */
enum class DIcon {
    Dashboard, Cart, Receipt, Undo, Users, Wallet, BarChart, Boxes, Package, BoxIn, BoxOut, Transfer,
    ClipboardCheck, Clock, Truck, FileText, Alert, Gear, Sync, Coins, Percent, MapPin, Key, Shield, Save, Trash,
    Bell, ChevronDown, ChevronLeft, ChevronRight, CollapseLeft, ExpandRight, LogOut, User, Info, Plus, Search,
    Pencil, More, TrendUp, Notebook, Store,
}

@Composable
fun DesktopIcon(icon: DIcon, tint: Color, modifier: Modifier = Modifier, strokeWidth: Float = 2f) = Canvas(modifier) {
    Pen(this, tint, strokeWidth).draw(icon)
}

private class Pen(val d: DrawScope, val color: Color, sw: Float) {
    val k = d.size.minDimension / 24f
    val ox = (d.size.width - 24f * k) / 2f
    val oy = (d.size.height - 24f * k) / 2f
    val stroke = Stroke(width = sw * k, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun p(x: Float, y: Float) = Offset(ox + x * k, oy + y * k)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        d.drawLine(color, p(x1, y1), p(x2, y2), stroke.width, StrokeCap.Round)

    /** Polilínea por pares (x, y). */
    fun poly(vararg c: Float, close: Boolean = false) {
        val path = Path().apply {
            moveTo(p(c[0], c[1]).x, p(c[0], c[1]).y)
            var i = 2
            while (i < c.size) { val q = p(c[i], c[i + 1]); lineTo(q.x, q.y); i += 2 }
            if (close) close()
        }
        d.drawPath(path, color, style = stroke)
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float = 0f) =
        d.drawRoundRect(color, p(x, y), Size(w * k, h * k), CornerRadius(r * k), style = stroke)

    fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) =
        if (fill) d.drawCircle(color, r * k, p(cx, cy)) else d.drawCircle(color, r * k, p(cx, cy), style = stroke)

    /** Arco de circunferencia; los ángulos en grados (0 = derecha, positivo = sentido horario). */
    fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) =
        d.drawArc(color, start, sweep, false, p(cx - r, cy - r), Size(2 * r * k, 2 * r * k), style = stroke)

    fun at(cx: Float, cy: Float, r: Float, deg: Float): Pair<Float, Float> {
        val a = deg * kotlin.math.PI.toFloat() / 180f
        return (cx + r * cos(a)) to (cy + r * sin(a))
    }

    fun draw(icon: DIcon) {
        when (icon) {
            DIcon.Dashboard -> { rect(3f, 3f, 7f, 9f, 1.5f); rect(14f, 3f, 7f, 5f, 1.5f); rect(14f, 12f, 7f, 9f, 1.5f); rect(3f, 16f, 7f, 5f, 1.5f) }
            DIcon.Cart -> {
                poly(2f, 3f, 4.5f, 3f, 7.2f, 15f, 18.5f, 15f, 20.8f, 7f, 5.4f, 7f)
                circle(8.5f, 20f, 1.4f, fill = true); circle(17.5f, 20f, 1.4f, fill = true)
            }
            DIcon.Receipt -> {
                poly(5f, 2.5f, 19f, 2.5f, 19f, 21.5f, 16.5f, 20f, 14f, 21.5f, 12f, 20f, 10f, 21.5f, 7.5f, 20f, 5f, 21.5f, close = true)
                line(9f, 8f, 15f, 8f); line(9f, 12f, 15f, 12f); line(9f, 16f, 13f, 16f)
            }
            DIcon.Undo -> { poly(9f, 14f, 4f, 9f, 9f, 4f); line(4f, 9f, 14.5f, 9f); arc(14.5f, 14.5f, 5.5f, -90f, 180f); line(14.5f, 20f, 10f, 20f) }
            DIcon.Users -> {
                circle(9f, 7.5f, 4f)
                line(2.5f, 21f, 2.5f, 19f); arc(6.5f, 19f, 4f, 180f, 90f); line(6.5f, 15f, 11.5f, 15f); arc(11.5f, 19f, 4f, 270f, 90f); line(15.5f, 19f, 15.5f, 21f)
                arc(15.5f, 7.5f, 4f, -70f, 140f)
                line(21.5f, 21f, 21.5f, 19f); arc(17.5f, 19f, 4f, 0f, -70f)
            }
            DIcon.Wallet -> { rect(3f, 6f, 18f, 14f, 2.5f); poly(17f, 6f, 17f, 3.5f, 6f, 3.5f, 3.5f, 5.5f); rect(14.5f, 10.5f, 6.5f, 5f, 1.5f); circle(17.2f, 13f, 0.9f, fill = true) }
            DIcon.BarChart -> { poly(3f, 3f, 3f, 21f, 21f, 21f); line(8f, 17f, 8f, 12f); line(13f, 17f, 13f, 7f); line(18f, 17f, 18f, 13f) }
            DIcon.Boxes -> { rect(2.5f, 13f, 8f, 8f, 1.2f); rect(13.5f, 13f, 8f, 8f, 1.2f); rect(8f, 3f, 8f, 8f, 1.2f); line(6.5f, 13f, 6.5f, 15.5f); line(17.5f, 13f, 17.5f, 15.5f); line(12f, 3f, 12f, 5.5f) }
            DIcon.Package -> { poly(12f, 2.5f, 20.5f, 7f, 20.5f, 17f, 12f, 21.5f, 3.5f, 17f, 3.5f, 7f, close = true); poly(3.5f, 7f, 12f, 11.5f, 20.5f, 7f); line(12f, 11.5f, 12f, 21.5f); line(7.8f, 4.8f, 16.2f, 9.3f) }
            DIcon.BoxIn -> { poly(3f, 14f, 3f, 20f, 21f, 20f, 21f, 14f); line(12f, 3f, 12f, 15f); poly(7f, 10f, 12f, 15f, 17f, 10f) }
            DIcon.BoxOut -> { poly(3f, 14f, 3f, 20f, 21f, 20f, 21f, 14f); line(12f, 15f, 12f, 3f); poly(7f, 8f, 12f, 3f, 17f, 8f) }
            DIcon.Transfer -> { poly(3f, 16f, 7f, 20f, 11f, 16f); line(7f, 20f, 7f, 4f); poly(13f, 8f, 17f, 4f, 21f, 8f); line(17f, 4f, 17f, 20f) }
            DIcon.ClipboardCheck -> { rect(5f, 4f, 14f, 18f, 2f); rect(8.5f, 2f, 7f, 4f, 1f); poly(9f, 14f, 11f, 16f, 15f, 12f) }
            DIcon.Clock -> { circle(12f, 12f, 9f); poly(12f, 7f, 12f, 12f, 15.5f, 14f) }
            DIcon.Truck -> {
                poly(2f, 17f, 2f, 6f, 14f, 6f, 14f, 17f); poly(14f, 9f, 18f, 9f, 22f, 13f, 22f, 17f, 20f, 17f); line(9f, 17f, 15f, 17f)
                circle(6.5f, 17.5f, 2f); circle(17.5f, 17.5f, 2f)
            }
            DIcon.FileText -> { poly(4f, 2f, 14f, 2f, 20f, 8f, 20f, 22f, 4f, 22f, close = true); poly(14f, 2f, 14f, 8f, 20f, 8f); line(8f, 13f, 16f, 13f); line(8f, 17f, 13f, 17f) }
            DIcon.Alert -> { poly(12f, 3f, 22f, 20.5f, 2f, 20.5f, close = true); line(12f, 9.5f, 12f, 13.5f); circle(12f, 17f, 1.1f, fill = true) }
            DIcon.Gear -> {
                circle(12f, 12f, 3f); circle(12f, 12f, 7f)
                for (i in 0 until 8) { val (x1, y1) = at(12f, 12f, 7f, i * 45f); val (x2, y2) = at(12f, 12f, 9.5f, i * 45f); line(x1, y1, x2, y2) }
            }
            DIcon.Sync -> {
                arc(12f, 12f, 8f, 200f, 130f); poly(14.5f, 7.5f, 18.9f, 8f, 19.5f, 3.5f)
                arc(12f, 12f, 8f, 20f, 130f); poly(9.5f, 16.5f, 5.1f, 16f, 4.5f, 20.5f)
            }
            DIcon.Coins -> { circle(8.5f, 8.5f, 6f); arc(15.5f, 15.5f, 6f, -80f, 260f); poly(7.5f, 6.5f, 8.5f, 6f, 8.5f, 11f) }
            DIcon.Percent -> { line(19f, 5f, 5f, 19f); circle(6.5f, 6.5f, 2.5f); circle(17.5f, 17.5f, 2.5f) }
            DIcon.MapPin -> {
                arc(12f, 10f, 8f, 150f, 240f)
                val (ax, ay) = at(12f, 10f, 8f, 150f); val (bx, by) = at(12f, 10f, 8f, 30f)
                poly(ax, ay, 12f, 22f, bx, by); circle(12f, 10f, 3f)
            }
            DIcon.Key -> { circle(7.5f, 15.5f, 4.5f); line(10.7f, 12.3f, 21f, 2f); poly(15.5f, 7.5f, 18.5f, 10.5f, 22f, 7f, 19f, 4f) }
            DIcon.Shield -> { poly(12f, 21.5f, 6.5f, 18.5f, 4f, 13f, 4f, 5.5f, 12f, 2.5f, 20f, 5.5f, 20f, 13f, 17.5f, 18.5f, close = true); poly(9f, 12f, 11f, 14f, 15f, 10f) }
            DIcon.Save -> { poly(3f, 3f, 16f, 3f, 21f, 8f, 21f, 21f, 3f, 21f, close = true); poly(7f, 3f, 7f, 8f, 15f, 8f); rect(7f, 13f, 10f, 8f) }
            DIcon.Trash -> { line(3f, 6f, 21f, 6f); poly(5f, 6f, 6f, 21f, 18f, 21f, 19f, 6f); poly(9f, 6f, 9f, 3f, 15f, 3f, 15f, 6f); line(10f, 11f, 10f, 17f); line(14f, 11f, 14f, 17f) }
            DIcon.Bell -> { arc(12f, 8.5f, 6f, 180f, 180f); poly(6f, 8.5f, 6f, 13f, 3.5f, 17f, 20.5f, 17f, 18f, 13f, 18f, 8.5f); line(10f, 21f, 14f, 21f) }
            DIcon.ChevronDown -> poly(6f, 9f, 12f, 15f, 18f, 9f)
            DIcon.ChevronLeft -> poly(15f, 6f, 9f, 12f, 15f, 18f)
            DIcon.ChevronRight -> poly(9f, 6f, 15f, 12f, 9f, 18f)
            DIcon.CollapseLeft -> { poly(11f, 17f, 6f, 12f, 11f, 7f); poly(18f, 17f, 13f, 12f, 18f, 7f) }
            DIcon.ExpandRight -> { poly(13f, 17f, 18f, 12f, 13f, 7f); poly(6f, 17f, 11f, 12f, 6f, 7f) }
            DIcon.LogOut -> { poly(9f, 3f, 5f, 3f, 5f, 21f, 9f, 21f); poly(16f, 17f, 21f, 12f, 16f, 7f); line(21f, 12f, 9f, 12f) }
            DIcon.User -> { circle(12f, 8f, 4f); arc(12f, 22f, 8f, 180f, 180f) }
            DIcon.Info -> { circle(12f, 12f, 9.5f); line(12f, 16.5f, 12f, 11f); circle(12f, 7.8f, 1.1f, fill = true) }
            DIcon.Plus -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            DIcon.Search -> { circle(11f, 11f, 7f); line(21f, 21f, 16f, 16f) }
            DIcon.Pencil -> { poly(4f, 20f, 4f, 16f, 15f, 5f, 19f, 9f, 8f, 20f, close = true); line(13f, 7f, 17f, 11f) }
            DIcon.More -> { circle(5f, 12f, 1.6f, fill = true); circle(12f, 12f, 1.6f, fill = true); circle(19f, 12f, 1.6f, fill = true) }
            DIcon.TrendUp -> { poly(3f, 17f, 9f, 11f, 13f, 15f, 21f, 7f); poly(15f, 7f, 21f, 7f, 21f, 13f) }
            DIcon.Notebook -> { rect(5f, 3f, 15f, 18f, 2f); line(3f, 7.5f, 7f, 7.5f); line(3f, 12f, 7f, 12f); line(3f, 16.5f, 7f, 16.5f); line(10.5f, 8f, 16f, 8f); line(10.5f, 12f, 14f, 12f) }
            DIcon.Store -> {
                poly(3f, 9f, 4.5f, 3.5f, 19.5f, 3.5f, 21f, 9f); arc(6f, 9f, 3f, 0f, 180f); arc(12f, 9f, 3f, 0f, 180f); arc(18f, 9f, 3f, 0f, 180f)
                poly(4.5f, 12f, 4.5f, 21f, 19.5f, 21f, 19.5f, 12f); rect(10f, 15f, 4f, 6f)
            }
        }
    }
}
