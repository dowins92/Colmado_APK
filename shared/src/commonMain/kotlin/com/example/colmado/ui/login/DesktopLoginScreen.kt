package com.example.colmado.ui.login

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.nowMillis
import com.example.colmado.data.UserRole
import com.example.colmado.db.App_user
import com.example.colmado.db.Location
import com.example.colmado.platform.formatDateTime
import com.example.colmado.ui.desktop.DIcon
import com.example.colmado.ui.desktop.DesktopIcon
import com.example.colmado.ui.desktop.longToday
import com.example.colmado.ui.theme.ColmadoColors
import kotlinx.coroutines.delay

private const val MAX_TRIES = 5
private const val LOCK_SECS = 30
private val Glass = Color.White.copy(alpha = 0.12f)
private val GlassBorder = Color.White.copy(alpha = 0.22f)

/**
 * Inicio de sesión del PC, al estilo de Windows 11: pantalla de bloqueo con la hora (se aparta
 * con una tecla o un clic), el usuario en grande en el centro con su caja de PIN y la lista de
 * los demás usuarios abajo a la izquierda. El PIN se escribe con el teclado.
 */
@Composable
internal fun DesktopLoginScreen(
    users: List<App_user>,
    verify: (App_user, String) -> App_user?,
    areasOf: (App_user) -> List<Location>,
    onLoggedIn: (App_user, Location?) -> Unit,
) {
    var locked by rememberSaveable { mutableStateOf(true) }
    // Como Windows: aparece el último usuario elegido (o el administrador)
    var selectedId by rememberSaveable { mutableStateOf(users.firstOrNull { it.role == UserRole.ADMIN.name }?.id ?: users.firstOrNull()?.id) }
    var authenticated by remember { mutableStateOf<App_user?>(null) }
    val selected = users.firstOrNull { it.id == selectedId } ?: users.firstOrNull()

    Box(Modifier.fillMaxSize().background(ColmadoColors.Navy)) {
        Backdrop()
        AnimatedContent(
            targetState = locked,
            transitionSpec = { (fadeIn(tween(350))).togetherWith(slideOutVertically(tween(350)) { -it / 3 } + fadeOut(tween(300))) },
        ) { isLocked ->
            if (isLocked) LockScreen(onUnlock = { locked = false })
            else Box(Modifier.fillMaxSize()) {
                val auth = authenticated
                when {
                    auth != null -> AreaChooser(auth, areasOf(auth), onPick = { onLoggedIn(auth, it) }, onBack = { authenticated = null })
                    selected != null -> PinBox(
                        user = selected,
                        verify = verify,
                        onSuccess = { ok ->
                            val areas = areasOf(ok)
                            if (areas.size <= 1 && (areas.isNotEmpty() || ok.role == UserRole.ADMIN.name)) onLoggedIn(ok, areas.firstOrNull())
                            else authenticated = ok
                        },
                        onBack = { locked = true },
                    )
                }
                if (auth == null && users.size > 1) OtherUsers(users, selected?.id) { selectedId = it.id }
                Brand()
            }
        }
    }
}

@Composable
private fun Backdrop() = LoginBackdrop()

/**
 * Fondo del inicio de sesión (PC y móvil): azul marino de Colmado con destellos suaves de azul y
 * naranja, como el fondo de Windows 11. Los destellos se colocan según el tamaño de la pantalla.
 */
@Composable
internal fun LoginBackdrop() {
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val m = maxOf(w, h)
        drawRect(Brush.linearGradient(listOf(Color(0xFF0B1F4D), ColmadoColors.Navy, Color(0xFF1C3F86)), start = Offset.Zero, end = Offset(w, h)))
        drawRect(Brush.radialGradient(listOf(Color(0xFF3D7BFF).copy(alpha = 0.45f), Color.Transparent), center = Offset(w * 0.85f, h * 0.18f), radius = m * 0.55f))
        drawRect(Brush.radialGradient(listOf(ColmadoColors.Orange.copy(alpha = 0.28f), Color.Transparent), center = Offset(w * 0.15f, h * 0.95f), radius = m * 0.5f))
        drawRect(Brush.radialGradient(listOf(Color(0xFF8FB4FF).copy(alpha = 0.18f), Color.Transparent), center = Offset(w * 0.55f, h * 0.6f), radius = m * 0.42f))
    }
}

/** Pantalla de bloqueo: hora y fecha grandes; cualquier tecla o clic la aparta. */
@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    var now by remember { mutableStateOf(nowMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = nowMillis() } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable()
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) { onUnlock(); true } else false }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onUnlock),
    ) {
        Column(Modifier.align(Alignment.TopCenter).padding(top = 110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatDateTime(now).substringAfter(' '), color = Color.White, fontSize = 120.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp)
            Text(longToday().replaceFirstChar { it.lowercase() }, color = Color.White.copy(alpha = 0.92f), fontSize = 26.sp, fontWeight = FontWeight.Medium)
        }
        Text(
            "Pulsa cualquier tecla o haz clic para iniciar sesión",
            color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
        )
        Brand()
    }
}

/** El usuario elegido en grande, con su caja de PIN (Enter o la flecha para entrar). */
@Composable
private fun BoxScope.PinBox(user: App_user, verify: (App_user, String) -> App_user?, onSuccess: (App_user) -> Unit, onBack: () -> Unit) {
    var pin by remember(user.id) { mutableStateOf("") }
    var failures by remember(user.id) { mutableIntStateOf(0) }
    var lockedSeconds by remember(user.id) { mutableIntStateOf(0) }
    var message by remember(user.id) { mutableStateOf<String?>(null) }
    val focus = remember(user.id) { FocusRequester() }
    LaunchedEffect(user.id) { runCatching { focus.requestFocus() } }
    LaunchedEffect(lockedSeconds > 0) {
        while (lockedSeconds > 0) { delay(1000); lockedSeconds-- }
        if (failures >= MAX_TRIES) { failures = 0; message = null }
    }

    fun submit() {
        if (lockedSeconds > 0 || pin.length < 4) return
        val ok = verify(user, pin)
        if (ok != null) { onSuccess(ok); return }
        failures++
        pin = ""
        if (failures >= MAX_TRIES) { lockedSeconds = LOCK_SECS; message = "Demasiados intentos." }
        else message = "El PIN no es correcto. Te quedan ${MAX_TRIES - failures} intentos."
        runCatching { focus.requestFocus() }
    }

    Column(Modifier.align(Alignment.Center).padding(bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BigAvatar(user, 176)
        Text(user.name, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 22.dp))
        Text(roleLabel(user), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(26.dp))
        val enabled = lockedSeconds == 0
        Row(
            Modifier.width(300.dp).height(44.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = if (enabled) 0.92f else 0.5f))
                .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                if (pin.isEmpty()) Text("PIN", color = Color(0xFF5B6478), fontSize = 15.sp)
                BasicTextField(
                    value = pin,
                    onValueChange = { t -> if (enabled) { pin = t.filter(Char::isDigit).take(6); message = null } },
                    singleLine = true,
                    enabled = enabled,
                    visualTransformation = PasswordVisualTransformation('●'),
                    textStyle = TextStyle(color = ColmadoColors.NavyText, fontSize = 17.sp, letterSpacing = 3.sp),
                    cursorBrush = SolidColor(ColmadoColors.Blue),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) { submit(); true }
                        else if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { onBack(); true }
                        else false
                    },
                )
            }
            Box(
                Modifier.padding(4.dp).size(36.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (pin.length >= 4 && enabled) ColmadoColors.Orange else Color(0xFFE6E9F0))
                    .clickable(enabled = pin.length >= 4 && enabled, onClick = ::submit),
                contentAlignment = Alignment.Center,
            ) { DesktopIcon(DIcon.ChevronRight, if (pin.length >= 4 && enabled) Color.White else Color(0xFF9AA3B5), Modifier.size(18.dp)) }
        }
        val shown = if (lockedSeconds > 0) "Demasiados intentos. Espera $lockedSeconds s." else message
        Text(
            shown ?: "Escribe tu PIN y pulsa Enter",
            color = if (shown != null) Color(0xFFFFB4A8) else Color.White.copy(alpha = 0.65f),
            fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp).widthIn(max = 360.dp),
        )
    }
}

/** Después del PIN, si trabaja en varias áreas: dónde va a vender hoy. */
@Composable
private fun BoxScope.AreaChooser(user: App_user, areas: List<Location>, onPick: (Location) -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.align(Alignment.Center).widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BigAvatar(user, 110)
        Text("Hola, ${user.name.substringBefore(' ')}", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
        Text("¿En qué área de venta trabajarás hoy?", color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, modifier = Modifier.padding(bottom = 10.dp))
        if (areas.isEmpty()) Text("No tienes áreas de venta asignadas. Pide al administrador que te asigne una.", color = Color(0xFFFFB4A8), fontSize = 14.sp, textAlign = TextAlign.Center)
        areas.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Glass).border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                    .clickable { onPick(a) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopIcon(DIcon.Store, Color.White, Modifier.size(22.dp))
                Text(a.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 14.dp))
                DesktopIcon(DIcon.ChevronRight, Color.White.copy(alpha = 0.7f), Modifier.size(18.dp))
            }
        }
        Text(
            "Volver", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}

/** Lista de usuarios abajo a la izquierda, como en Windows. */
@Composable
private fun BoxScope.OtherUsers(users: List<App_user>, selectedId: String?, onPick: (App_user) -> Unit) {
    Column(
        Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 28.dp).width(260.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        users.forEach { u ->
            val on = u.id == selectedId
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (on) Color.White.copy(alpha = 0.2f) else Color.Transparent)
                    .clickable { onPick(u) }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BigAvatar(u, 38)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(u.name, color = Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (on) Text(roleLabel(u), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.Brand() {
    Column(Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 30.dp), horizontalAlignment = Alignment.End) {
        Text("Colmado", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Box(Modifier.padding(top = 2.dp).width(54.dp).height(3.dp).clip(RoundedCornerShape(50)).background(ColmadoColors.Orange))
        Text("KHRONOS DeV", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Avatar circular con las iniciales (naranja el administrador, azul los vendedores). */
@Composable
internal fun BigAvatar(user: App_user, size: Int) {
    val admin = user.role == UserRole.ADMIN.name
    val colors = if (admin) listOf(Color(0xFFFFB347), ColmadoColors.Orange) else listOf(Color(0xFF6FA2FF), ColmadoColors.Blue)
    val initials = user.name.trim().split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Brush.linearGradient(colors)).border((size / 60f).coerceAtLeast(1f).dp, Color.White.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(initials, color = Color.White, fontSize = (size * 0.36f).sp, fontWeight = FontWeight.SemiBold) }
}
