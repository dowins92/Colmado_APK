package com.example.colmado.ui.login

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.db.App_user
import com.example.colmado.db.Location
import com.example.colmado.platform.BiometricAuth
import com.example.colmado.platform.BiometricResult
import com.example.colmado.platform.NoBiometrics
import com.example.colmado.ui.account.FingerprintIcon
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.SpeedCart
import com.example.colmado.ui.theme.ColmadoColors
import kotlinx.coroutines.delay

private const val MAX_ATTEMPTS = 5
private const val LOCK_SECONDS = 30

/**
 * Inicio de sesión: usuario → PIN → área de venta (si hay más de una).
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

    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val user = authenticated
            when {
                user != null -> {
                    BrandBanner("Hola, ${user.name.substringBefore(' ')}", "¿En qué área de venta trabajarás hoy?")
                    AreaPicker(user, areasOf(user), onPick = { onLoggedIn(user, it) }, onBack = { authenticated = null })
                }
                selected != null -> {
                    BrandBanner("Inicia sesión", "Teclea tu PIN")
                    PinEntry(
                        user = selected,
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
                    BrandBanner("¿Quién eres?", "Elige tu usuario para entrar en Colmado")
                    UserPicker(users) { selectedId = it.id }
                    shopLink?.let { Box(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) { it() } }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun UserPicker(users: List<App_user>, onPick: (App_user) -> Unit) {
    Column(
        Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        users.forEach { u ->
            Row(
                Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                    .background(Color.White).clickable { onPick(u) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatar(u)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(u.name, color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(roleLabel(u), color = Muted, fontSize = 13.sp)
                }
                Chevron(Modifier.size(22.dp), color = ColmadoColors.NavyText)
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
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UserAvatar(user, size = 48)
            Column(Modifier.padding(start = 12.dp)) {
                Text(user.name, color = ColmadoColors.NavyText, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(roleLabel(user), color = Muted, fontSize = 13.sp)
            }
        }
        PinDots(pin.length, 6, errorKey)
        val shown = if (lockedSeconds > 0) "Demasiados intentos. Espera $lockedSeconds s." else message
        Text(shown ?: " ", color = Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, minLines = 2)
        PinPad(
            onDigit = { d -> if (lockedSeconds == 0 && pin.length < 6) { pin += d; message = null } },
            onDelete = { pin = pin.dropLast(1) },
            onConfirm = ::submit,
            confirmEnabled = lockedSeconds == 0 && pin.length >= 4,
        )
        if (biometricOn) {
            Row(
                Modifier.clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Blue.copy(alpha = 0.1f))
                    .clickable(onClick = ::askFingerprint).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FingerprintIcon(Modifier.size(26.dp), ColmadoColors.Blue)
                Text("Entrar con huella", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
            }
        }
        if (canChangeUser) {
            Text(
                "Cambiar de usuario",
                color = ColmadoColors.Blue,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onChangeUser).padding(10.dp),
            )
        }
    }
}

@Composable
private fun AreaPicker(user: App_user, areas: List<Location>, onPick: (Location) -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (areas.isEmpty()) {
            Text(
                "No tienes áreas de venta asignadas. Pide al administrador que te asigne una.",
                color = Danger, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp),
            )
        }
        areas.forEach { area ->
            Row(
                Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                    .background(Color.White).clickable { onPick(area) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(ColmadoColors.Blue), contentAlignment = Alignment.Center) {
                    SpeedCart(Modifier.size(width = 30.dp, height = 26.dp), speedLines = false)
                }
                Text(area.name, color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
                Chevron(Modifier.size(22.dp), color = ColmadoColors.NavyText)
            }
        }
        Text(
            "Salir",
            color = ColmadoColors.Blue,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp).width(120.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onBack).padding(10.dp),
            textAlign = TextAlign.Center,
        )
    }
}
