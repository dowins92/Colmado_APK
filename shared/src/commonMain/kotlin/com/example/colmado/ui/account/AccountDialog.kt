package com.example.colmado.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.colmado.db.Location
import com.example.colmado.session.Session
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.PowerIcon
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.platform.ShopGuestController
import com.example.colmado.platform.ShopGuestStatus
import com.example.colmado.platform.rememberShopGuest
import com.example.colmado.platform.formatDateTime

/** Abre el menú de usuario desde el icono de la cabecera (lo provee la navegación de la app). */
val LocalOpenUserMenu = compositionLocalOf<(() -> Unit)?> { null }

private val Danger = Color(0xFFD93025)
private val Success = Color(0xFF1FA34A)
private val Muted = Color(0xFF6B7A99)

/** Qué puede hacer el menú; las acciones devuelven un mensaje de error o null si fueron bien. */
class AccountActions(
    val biometricAvailable: Boolean,
    val biometricEnabled: Boolean,
    val salesAreas: List<Location>,
    val onEnableBiometric: (pin: String, done: (String?) -> Unit) -> Unit,
    val onDisableBiometric: () -> Unit,
    val onChangePin: (current: String, new: String) -> String?,
    val onChangeArea: (Location) -> Unit,
    val onLogout: () -> Unit,
)

private enum class Panel { Menu, EnableBiometric, ChangePin, ChangeArea }

/** Menú de usuario: datos de la sesión, huella (solo administrador), PIN, área y cerrar sesión. */
@Composable
fun AccountDialog(session: Session, actions: AccountActions, onDismiss: () -> Unit) {
    var panel by remember { mutableStateOf(Panel.Menu) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // mensaje, ¿es error?

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Cabecera: quién ha iniciado sesión
            Row(verticalAlignment = Alignment.CenterVertically) {
                val initials = session.user.name.trim().split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(if (session.isAdmin) ColmadoColors.Orange else ColmadoColors.Blue),
                    contentAlignment = Alignment.Center,
                ) { Text(initials, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                Column(Modifier.padding(start = 14.dp)) {
                    Text(session.user.name, color = ColmadoColors.NavyText, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        (if (session.isAdmin) "Administrador" else "Vendedor") + (session.location?.let { " · ${it.name}" } ?: ""),
                        color = Muted, fontSize = 13.sp,
                    )
                }
            }
            HorizontalDivider(color = Color(0xFFE3EAF5))
            notice?.let { (text, isError) ->
                Text(
                    text, color = if (isError) Danger else Success, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background((if (isError) Danger else Success).copy(alpha = 0.1f)).padding(10.dp),
                )
            }

            when (panel) {
                Panel.Menu -> {
                    if (session.isAdmin) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            FingerprintIcon(Modifier.size(28.dp), ColmadoColors.Blue)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text("Entrar con huella", color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    when {
                                        !actions.biometricAvailable -> "Registra una huella en los Ajustes del móvil para usarla"
                                        actions.biometricEnabled -> "Activada en este dispositivo"
                                        else -> "Sin teclear el PIN (el PIN sigue valiendo)"
                                    },
                                    color = Muted, fontSize = 12.sp,
                                )
                            }
                            Switch(
                                checked = actions.biometricEnabled,
                                enabled = actions.biometricAvailable || actions.biometricEnabled,
                                onCheckedChange = { on ->
                                    notice = null
                                    if (on) panel = Panel.EnableBiometric
                                    else { actions.onDisableBiometric(); notice = "Entrada con huella desactivada" to false }
                                },
                                colors = SwitchDefaults.colors(checkedTrackColor = ColmadoColors.Blue),
                            )
                        }
                    }
                    // Móvil de la vendedora: enlace con la tienda abierta en el móvil de la dueña
                    run {
                        val guest = rememberShopGuest()
                        if (guest != null && (guest.isShopGuestDevice || !session.isAdmin)) ShopLinkRow(guest)
                    }
                    MenuRow("Cambiar mi PIN") { notice = null; panel = Panel.ChangePin }
                    if (actions.salesAreas.size > 1) MenuRow("Cambiar de área de venta") { notice = null; panel = Panel.ChangeArea }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = actions.onLogout).padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PowerIcon(Modifier.size(22.dp), Danger)
                        Text("Cerrar sesión", color = Danger, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                Panel.EnableBiometric -> PinForm(
                    title = "Confirma tu PIN para activar la huella",
                    fields = listOf("PIN actual"),
                    submitLabel = "Continuar",
                    onCancel = { panel = Panel.Menu },
                    onSubmit = { values, setError ->
                        actions.onEnableBiometric(values[0]) { error ->
                            if (error == null) { notice = "Entrada con huella activada" to false; panel = Panel.Menu }
                            else setError(error)
                        }
                    },
                )
                Panel.ChangePin -> PinForm(
                    title = "Cambiar mi PIN",
                    fields = listOf("PIN actual", "Nuevo PIN (4 a 6 cifras)", "Repite el nuevo PIN"),
                    submitLabel = "Guardar",
                    onCancel = { panel = Panel.Menu },
                    onSubmit = { values, setError ->
                        when {
                            values[1] != values[2] -> setError("Los PIN nuevos no coinciden")
                            else -> {
                                val error = actions.onChangePin(values[0], values[1])
                                if (error == null) { notice = "PIN actualizado" to false; panel = Panel.Menu } else setError(error)
                            }
                        }
                    },
                )
                Panel.ChangeArea -> {
                    Text("¿En qué área trabajarás?", color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    actions.salesAreas.forEach { area ->
                        val current = area.id == session.location?.id
                        MenuRow(area.name + if (current) "  ✓" else "") { actions.onChangeArea(area); onDismiss() }
                    }
                    Text("Volver", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { panel = Panel.Menu }.padding(8.dp))
                }
            }
        }
    }
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Chevron(Modifier.size(18.dp), color = Muted)
    }
}

/** Formulario de PIN con teclado numérico del sistema y cifras ocultas. */
@Composable
private fun PinForm(
    title: String,
    fields: List<String>,
    submitLabel: String,
    onCancel: () -> Unit,
    onSubmit: (values: List<String>, setError: (String) -> Unit) -> Unit,
) {
    var values by remember { mutableStateOf(List(fields.size) { "" }) }
    var error by remember { mutableStateOf<String?>(null) }
    Text(title, color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    fields.forEachIndexed { i, label ->
        OutlinedTextField(
            value = values[i],
            onValueChange = { v -> values = values.toMutableList().also { it[i] = v.filter(Char::isDigit).take(6) }; error = null },
            label = { Text(label) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ColmadoColors.Blue, unfocusedBorderColor = Color(0xFFD5DFEF)),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    error?.let { Text(it, color = Danger, fontSize = 14.sp) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFEEF1F6)).clickable(onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) { Text("Cancelar", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold) }
        val ready = values.all { it.length >= 4 }
        Box(
            Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(12.dp))
                .background(if (ready) ColmadoColors.Orange else Color(0xFFF3C9A3))
                .clickable(enabled = ready) { onSubmit(values) { error = it } },
            contentAlignment = Alignment.Center,
        ) { Text(submitLabel, color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
    }
}

/** Icono de huella dactilar: arcos en "U" invertida anidados que bajan en líneas. */
@Composable
fun FingerprintIcon(modifier: Modifier = Modifier, color: Color = ColmadoColors.NavyText) = Canvas(modifier) {
    val s = size.minDimension
    val cx = size.width / 2
    val top = size.height * 0.08f
    val w = s * 0.07f
    // (semiancho, cuánto baja cada lado): cuanto más externo, más alto y más largo
    listOf(0.10f to 0.30f, 0.20f to 0.42f, 0.30f to 0.50f, 0.40f to 0.40f).forEachIndexed { i, (half, drop) ->
        val r = s * half
        val y0 = top + (3 - i) * s * 0.10f
        drawArc(color, 180f, 180f, false, Offset(cx - r, y0), Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Round))
        val yMid = y0 + r
        drawLine(color, Offset(cx - r, yMid), Offset(cx - r, yMid + s * drop), w, StrokeCap.Round)
        drawLine(color, Offset(cx + r, yMid), Offset(cx + r, yMid + s * drop * 0.7f), w, StrokeCap.Round)
    }
    drawLine(color, Offset(cx, top + s * 0.40f), Offset(cx, top + s * 0.78f), w, StrokeCap.Round)
}

/** Estado del enlace con la tienda y botón para escanear el código del día. */
@Composable
private fun ShopLinkRow(guest: ShopGuestController) {
    val status = guest.state.value.status
    val (text, color) = when (status) {
        is ShopGuestStatus.Connected -> "Al día · última actualización ${formatDateTime(status.lastSync).substringAfter(' ')}" to Success
        is ShopGuestStatus.Joined -> "Datos importados" to Success
        is ShopGuestStatus.Working -> status.step to Muted
        is ShopGuestStatus.Reconnecting -> status.message to Danger
        is ShopGuestStatus.Failed -> status.message to Danger
        ShopGuestStatus.Idle -> "Sin enlazar: escanea el código de la tienda abierta" to Muted
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Enlace con la tienda", color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(text, color = color, fontSize = 13.sp)
        if (status !is ShopGuestStatus.Connected && status !is ShopGuestStatus.Working) {
            Text(
                "Escanear código de la tienda",
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(ColmadoColors.Blue)
                    .clickable { guest.scanAndConnect() }.padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}
