package com.example.colmado.ui.login

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.nowMillis
import com.example.colmado.db.App_user
import com.example.colmado.db.Location
import com.example.colmado.platform.BiometricAuth
import com.example.colmado.platform.BiometricResult
import com.example.colmado.platform.NoBiometrics
import com.example.colmado.platform.formatDateTime
import com.example.colmado.ui.account.FingerprintIcon
import com.example.colmado.ui.desktop.DIcon
import com.example.colmado.ui.desktop.DesktopIcon
import com.example.colmado.ui.desktop.longToday
import com.example.colmado.ui.theme.ColmadoColors
import kotlinx.coroutines.delay

private const val MAX_ATTEMPTS = 5
private const val LOCK_SECONDS = 30
private val Glass = Color.White.copy(alpha = 0.12f)
private val GlassBorder = Color.White.copy(alpha = 0.22f)
private val SoftWhite = Color.White.copy(alpha = 0.72f)
private val ErrorPink = Color(0xFFFFB4A8)

/**
 * Inicio de sesión: usuario → PIN → área de venta (si hay más de una).
 * En el móvil, con el mismo estilo que el del PC: fondo azul de Colmado con destellos, la hora,
 * avatares grandes y teclado de cristal. En el PC se usa [DesktopLoginScreen].
 * @param verify comprueba el PIN; devuelve el usuario autenticado o null.
 */
@Composable
fun LoginScreen(
    users: List<App_user>,
    verify: (App_user, String) -> App_user?,
    areasOf: (App_user) -> List<Location>,
    onLoggedIn: (App_user, Location?) -> Unit,
    biometric: BiometricAuth = NoBiometrics,
    /** Móvil de venta: enlace con la tienda, visible sin entrar con ninguna cuenta. */
    shopLink: (@Composable () -> Unit)? = null,
) {
    // PC: inicio de sesión al estilo de Windows 11
    if (com.example.colmado.LocalDesktopShell.current) {
        DesktopLoginScreen(users, verify, areasOf, onLoggedIn)
        return
    }
    // Si solo existe el administrador, se va directo al PIN
    var selectedId by rememberSaveable { mutableStateOf(users.singleOrNull()?.id) }
    var authenticated by remember { mutableStateOf<App_user?>(null) }
    val selected = users.firstOrNull { it.id == selectedId }
    val step = when {
        authenticated != null -> 2
        selected != null -> 1
        else -> 0
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Navy)) {
        LoginBackdrop()
        Column(
            Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight).statusBarsPadding().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween, // la marca queda abajo del todo
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Clock(compact = step == 1)
            AnimatedContent(step, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }) { s ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (s) {
                        2 -> authenticated?.let { user ->
                            AreaPicker(user, areasOf(user), onPick = { onLoggedIn(user, it) }, onBack = { authenticated = null })
                        }
                        1 -> selected?.let { sel ->
                            PinEntry(
                                user = sel,
                                canChangeUser = users.size > 1,
                                verify = verify,
                                onSuccess = { ok ->
                                    val areas = areasOf(ok)
                                    if (areas.size <= 1 && (areas.isNotEmpty() || ok.role == "ADMIN")) onLoggedIn(ok, areas.firstOrNull())
                                    else authenticated = ok
                                },
                                onChangeUser = { selectedId = null },
                                biometric = biometric,
                            )
                        }
                        else -> {
                            UserPicker(users) { selectedId = it.id }
                            shopLink?.let { Box(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) { it() } }
                        }
                    }
                }
            }
            }
            Brand()
        }
    }
}

/** La hora y la fecha arriba, como la pantalla de bloqueo. */
@Composable
private fun Clock(compact: Boolean) {
    var now by remember { mutableStateOf(nowMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = nowMillis() } }
    Column(Modifier.padding(top = if (compact) 18.dp else 44.dp, bottom = if (compact) 10.dp else 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(formatDateTime(now).substringAfter(' '), color = Color.White, fontSize = if (compact) 34.sp else 72.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
        Text(longToday().replaceFirstChar { it.lowercase() }, color = SoftWhite, fontSize = if (compact) 13.sp else 17.sp)
    }
}

/** ¿Quién eres? Tarjetas de cristal con el avatar de cada usuario. */
@Composable
private fun UserPicker(users: List<App_user>, onPick: (App_user) -> Unit) {
    Column(
        Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("¿Quién eres?", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Text("Elige tu usuario para entrar en Colmado", color = SoftWhite, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
        users.forEach { u ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Glass).border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                    .clickable { onPick(u) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BigAvatar(u, 54)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(u.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(roleLabel(u), color = SoftWhite, fontSize = 13.sp)
                }
                DesktopIcon(DIcon.ChevronRight, Color.White.copy(alpha = 0.8f), Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun PinEntry(
    user: App_user,
    canChangeUser: Boolean,
    verify: (App_user, String) -> App_user?,
    onSuccess: (App_user) -> Unit,
    onChangeUser: () -> Unit,
    biometric: BiometricAuth,
) {
    var pin by remember(user.id) { mutableStateOf("") }
    var errorKey by remember(user.id) { mutableIntStateOf(0) }
    var failures by remember(user.id) { mutableIntStateOf(0) }
    var lockedSeconds by remember(user.id) { mutableIntStateOf(0) }
    var message by remember(user.id) { mutableStateOf<String?>(null) }

    // Bloqueo temporal tras varios intentos fallidos
    LaunchedEffect(lockedSeconds > 0) {
        while (lockedSeconds > 0) {
            delay(1000)
            lockedSeconds--
        }
        if (failures >= MAX_ATTEMPTS) { failures = 0; message = null }
    }

    // Huella: solo si este usuario (el administrador) la activó en este dispositivo
    var biometricOn by remember(user.id) { mutableStateOf(user.role == "ADMIN" && biometric.enabledUserId() == user.id) }
    fun askFingerprint() {
        biometric.authenticate { result ->
            when (result) {
                is BiometricResult.Success -> if (result.userId == user.id) onSuccess(user) else message = "La huella no corresponde a este usuario."
                BiometricResult.Invalidated -> {
                    biometricOn = false
                    message = "Se registró una huella nueva en el móvil. Entra con tu PIN y vuelve a activar la huella."
                }
                is BiometricResult.Error -> message = result.message
                BiometricResult.Cancelled -> Unit // sigue con el PIN
            }
        }
    }
    // Se pide la huella nada más llegar, una sola vez
    LaunchedEffect(user.id) { if (biometricOn) askFingerprint() }

    fun submit() {
        val ok = verify(user, pin)
        if (ok != null) { onSuccess(ok); return }
        failures++
        errorKey++
        pin = ""
        if (failures >= MAX_ATTEMPTS) {
            lockedSeconds = LOCK_SECONDS
            message = "Demasiados intentos."
        } else {
            message = "PIN incorrecto. Te quedan ${MAX_ATTEMPTS - failures} intentos."
        }
    }

    Column(
        Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BigAvatar(user, 104)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(user.name, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(roleLabel(user), color = SoftWhite, fontSize = 14.sp)
        }
        PinDots(pin.length, 6, errorKey, dark = true)
        val shown = if (lockedSeconds > 0) "Demasiados intentos. Espera $lockedSeconds s." else message
        Text(shown ?: "Teclea tu PIN", color = if (shown != null) ErrorPink else SoftWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, minLines = 2)
        PinPad(
            onDigit = { d -> if (lockedSeconds == 0 && pin.length < 6) { pin += d; message = null } },
            onDelete = { pin = pin.dropLast(1) },
            onConfirm = ::submit,
            confirmEnabled = lockedSeconds == 0 && pin.length >= 4,
            dark = true,
        )
        if (biometricOn) {
            Row(
                Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Glass).border(1.dp, GlassBorder, RoundedCornerShape(50))
                    .clickable(onClick = ::askFingerprint).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FingerprintIcon(Modifier.size(24.dp), Color.White)
                Text("Entrar con huella", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
            }
        }
        if (canChangeUser) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onChangeUser).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopIcon(DIcon.Users, Color.White, Modifier.size(18.dp))
                Text("Cambiar de usuario", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun AreaPicker(user: App_user, areas: List<Location>, onPick: (Location) -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BigAvatar(user, 84)
        Text("Hola, ${user.name.substringBefore(' ')}", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        Text("¿En qué área de venta trabajarás hoy?", color = SoftWhite, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
        if (areas.isEmpty()) {
            Text(
                "No tienes áreas de venta asignadas. Pide al administrador que te asigne una.",
                color = ErrorPink, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp),
            )
        }
        areas.forEach { area ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Glass).border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                    .clickable { onPick(area) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    DesktopIcon(DIcon.Store, Color.White, Modifier.size(24.dp))
                }
                Text(area.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
                DesktopIcon(DIcon.ChevronRight, Color.White.copy(alpha = 0.8f), Modifier.size(22.dp))
            }
        }
        Text(
            "Salir",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp).width(120.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onBack).padding(10.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Brand() {
    Column(Modifier.padding(top = 18.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Colmado", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Box(Modifier.padding(top = 2.dp).width(46.dp).height(3.dp).clip(RoundedCornerShape(50)).background(ColmadoColors.Orange))
        Text("KHRONOS DeV", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
    }
}
