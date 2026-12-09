package com.example.colmado.ui.login

import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import colmado.shared.generated.resources.Res
import colmado.shared.generated.resources.colmado_logo
import com.example.colmado.data.UserRole
import com.example.colmado.db.App_user
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.theme.ColmadoColors
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

internal val Danger = Color(0xFFD93025)
internal val Muted = Color(0xFF6B7A99)

/** Cabecera azul con el logo, común a la creación del administrador y al inicio de sesión. */
@Composable
internal fun BrandBanner(title: String, subtitle: String) {
    Box(Modifier.fillMaxWidth()) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawPath(Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.84f)
                quadraticTo(w * 0.5f, h * 1.02f, 0f, h * 0.88f); close()
            }, ColmadoColors.Orange)
            drawPath(
                Path().apply {
                    moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.78f)
                    quadraticTo(w * 0.5f, h * 0.98f, 0f, h * 0.82f); close()
                },
                Brush.radialGradient(listOf(Color(0xFF1748A8), ColmadoColors.Navy), center = Offset(w * 0.5f, h * 0.3f), radius = w * 0.9f),
            )
        }
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 16.dp, bottom = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(Res.drawable.colmado_logo),
                contentDescription = "Colmado",
                modifier = Modifier.size(72.dp).shadow(8.dp, RoundedCornerShape(19)).clip(RoundedCornerShape(19)),
            )
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 10.dp))
            Text(subtitle, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center)
        }
    }
}

/** Círculo con las iniciales del usuario: naranja el administrador, azul los vendedores. */
@Composable
internal fun UserAvatar(user: App_user, size: Int = 56) {
    val initials = user.name.trim().split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .background(if (user.role == UserRole.ADMIN.name) ColmadoColors.Orange else if (user.role == UserRole.PRODUCER.name) com.example.colmado.ui.elaboracion.ElabGreen else ColmadoColors.Blue),
        contentAlignment = Alignment.Center,
    ) { Text(initials.ifEmpty { "?" }, color = Color.White, fontSize = (size * 0.38f).sp, fontWeight = FontWeight.Bold) }
}

internal fun roleLabel(user: App_user) = com.example.colmado.data.roleLabel(user.role)

/** Puntos que muestran cuántas cifras del PIN se han tecleado; se sacuden si el PIN es incorrecto. */
@Composable
internal fun PinDots(length: Int, maxLength: Int, errorKey: Int, dark: Boolean = false) {
    val ink = if (dark) Color.White else ColmadoColors.NavyText
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorKey) {
        if (errorKey > 0) {
            listOf(18f, -16f, 12f, -8f, 4f, 0f).forEach { shake.animateTo(it, tween(45)) }
        }
    }
    Row(
        Modifier.offset { IntOffset(shake.value.roundToInt(), 0) },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(maxLength) { i ->
            val filled = i < length
            Box(
                Modifier.size(18.dp).clip(CircleShape)
                    .background(if (filled) ink else Color.Transparent)
                    .border(2.dp, if (errorKey > 0 && length == 0) (if (dark) Color(0xFFFFB4A8) else Danger) else ink.copy(alpha = if (dark) 0.55f else 0.4f), CircleShape)
            )
        }
    }
}

/** Teclado numérico grande para teclear el PIN rápido en el mostrador. */
@Composable
internal fun PinPad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean,
    modifier: Modifier = Modifier,
    /** Teclas de cristal sobre el fondo azul del inicio de sesión. */
    dark: Boolean = false,
) {
    val rows = listOf("123", "456", "789")
    val keyBg = if (dark) Color.White.copy(alpha = 0.14f) else Color.White
    val keyInk = if (dark) Color.White else ColmadoColors.NavyText
    // También con el teclado físico (PC o teclado conectado): cifras, borrar y Enter
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val keys = Modifier.focusRequester(focus).focusable().onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val digit = DIGIT_KEYS[e.key]
        when {
            digit != null -> { onDigit(digit); true }
            e.key == Key.Backspace || e.key == Key.Delete -> { onDelete(); true }
            e.key == Key.Enter || e.key == Key.NumPadEnter -> { if (confirmEnabled) onConfirm(); true }
            else -> false
        }
    }
    Column(modifier.then(keys).widthIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { d -> PadKey(d.toString(), keyBg, keyInk, glass = dark) { onDigit(d) } }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            PadKey("⌫", background = Color.Transparent, textColor = keyInk, onClick = onDelete)
            PadKey("0", keyBg, keyInk, glass = dark) { onDigit('0') }
            Box(
                Modifier.size(76.dp).clip(CircleShape)
                    .background(if (confirmEnabled) ColmadoColors.Orange else if (dark) ColmadoColors.Orange.copy(alpha = 0.35f) else Color(0xFFF3C9A3))
                    .clickable(enabled = confirmEnabled, onClick = onConfirm),
                contentAlignment = Alignment.Center,
            ) { Chevron(Modifier.size(30.dp)) }
        }
    }
}

@Composable
private fun PadKey(
    label: String,
    background: Color = Color.White,
    textColor: Color = ColmadoColors.NavyText,
    glass: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(76.dp)
            .then(if (background == Color.White) Modifier.shadow(3.dp, CircleShape) else Modifier)
            .clip(CircleShape).background(background)
            .then(if (glass) Modifier.border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = textColor, fontSize = 28.sp, fontWeight = if (glass) FontWeight.SemiBold else FontWeight.Bold) }
}

/** Teclas de cifras (fila de arriba y teclado numérico). */
private val DIGIT_KEYS: Map<Key, Char> = mapOf(
    Key.Zero to '0', Key.One to '1', Key.Two to '2', Key.Three to '3', Key.Four to '4',
    Key.Five to '5', Key.Six to '6', Key.Seven to '7', Key.Eight to '8', Key.Nine to '9',
    Key.NumPad0 to '0', Key.NumPad1 to '1', Key.NumPad2 to '2', Key.NumPad3 to '3', Key.NumPad4 to '4',
    Key.NumPad5 to '5', Key.NumPad6 to '6', Key.NumPad7 to '7', Key.NumPad8 to '8', Key.NumPad9 to '9',
)
