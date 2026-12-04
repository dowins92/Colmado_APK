package com.example.colmado.ui.activation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import colmado.shared.generated.resources.Res
import colmado.shared.generated.resources.colmado_logo
import colmado.shared.generated.resources.khronos_emblem
import com.example.colmado.platform.rememberDeviceCode
import com.example.colmado.platform.rememberShareText
import com.example.colmado.platform.rememberTextFilePicker
import com.example.colmado.ui.theme.ColmadoColors
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

/** Estado del intento de activación que se muestra al usuario. */
sealed interface ActivationStatus {
    data object Idle : ActivationStatus
    data object Checking : ActivationStatus
    data class Failed(val reason: String) : ActivationStatus
}

private val Success = Color(0xFF1FA34A)
private val Danger = Color(0xFFD93025)
private val Muted = Color(0xFF6B7A99)

/**
 * Activación de Colmado: muestra el código de dispositivo (texto y QR) para pedir la licencia
 * y permite cargar el archivo .lic o pegar su contenido.
 *
 * El código es determinista (no cambia al cerrar o reinstalar la app), así que la licencia se
 * puede cargar en cualquier momento posterior.
 *
 * @param status resultado del último intento.
 * @param onLicense recibe el contenido de la licencia para verificarlo.
 * @param onSkip acceso temporal mientras la verificación no esté implementada (modo desarrollo).
 */
@Composable
fun ActivationScreen(
    status: ActivationStatus,
    onLicense: (String) -> Unit,
    onSkip: (() -> Unit)? = null,
) {
    val deviceCode = rememberDeviceCode()
    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        val wide = maxWidth >= 760.dp
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .fillMaxWidth()
                .heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ActivationHeader()
            val steps = Modifier.widthIn(max = if (wide) 980.dp else 560.dp).fillMaxWidth().padding(horizontal = 16.dp)
            if (wide) {
                Row(steps, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    DeviceCodeCard(deviceCode, Modifier.weight(1f))
                    LicenseCard(status, onLicense, Modifier.weight(1f))
                }
            } else {
                Column(steps, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    DeviceCodeCard(deviceCode)
                    LicenseCard(status, onLicense)
                }
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.weight(1f))
            SupportFooter(onSkip)
        }
        // Franja azul tras la barra de estado para que la hora y la batería se lean al hacer scroll
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(ColmadoColors.Navy)
        )
    }
}

@Composable
private fun ActivationHeader() {
    Box(Modifier.fillMaxWidth()) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val band = Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.84f)
                quadraticTo(w * 0.5f, h * 1.02f, 0f, h * 0.88f); close()
            }
            drawPath(band, ColmadoColors.Orange)
            val navy = Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.78f)
                quadraticTo(w * 0.5f, h * 0.98f, 0f, h * 0.82f); close()
            }
            drawPath(
                navy,
                Brush.radialGradient(
                    listOf(Color(0xFF1748A8), ColmadoColors.Navy),
                    center = Offset(w * 0.5f, h * 0.3f),
                    radius = w * 0.9f,
                ),
            )
        }
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 18.dp, bottom = 46.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(Res.drawable.colmado_logo),
                contentDescription = "Colmado",
                modifier = Modifier.size(84.dp).shadow(10.dp, RoundedCornerShape(19)).clip(RoundedCornerShape(19)),
            )
            Text(
                "Activa tu Colmado",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                "Necesitas una licencia para este dispositivo",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp,
                fontStyle = FontStyle.Italic,
            )
        }
    }
}

/** Paso 1: el código de dispositivo, su QR y las acciones para enviarlo. */
@Composable
private fun DeviceCodeCard(deviceCode: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    val share = rememberShareText()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }
    StepCard(number = 1, title = "Envía este código", subtitle = "Compártelo con tu proveedor para recibir la licencia", modifier = modifier) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 4.dp)
                .size(184.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .border(BorderStroke(2.dp, Color(0xFFE3EAF5)), RoundedCornerShape(18.dp))
                .padding(12.dp),
        ) {
            Image(
                rememberQrCodePainter("COLMADO:DISPOSITIVO:$deviceCode"),
                contentDescription = "Código QR del dispositivo",
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            deviceCode,
            color = ColmadoColors.NavyText,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ColmadoColors.BackgroundBottom)
                .padding(vertical = 12.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton(
                if (copied) "¡Copiado!" else "Copiar",
                background = if (copied) Success else ColmadoColors.Blue,
                modifier = Modifier.weight(1f),
            ) {
                clipboard.setText(AnnotatedString(deviceCode))
                copied = true
            }
            ActionButton("Compartir", background = ColmadoColors.Navy, modifier = Modifier.weight(1f)) {
                share("Hola, necesito la licencia de Colmado para este dispositivo.\nCódigo: $deviceCode")
            }
        }
        Text(
            "Este código es fijo para este dispositivo: aunque cierres la app, seguirá siendo el mismo.",
            color = Muted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
    }
}

/** Paso 2: cargar el archivo .lic o pegar el texto de la licencia. */
@Composable
private fun LicenseCard(status: ActivationStatus, onLicense: (String) -> Unit, modifier: Modifier = Modifier) {
    // rememberSaveable: el texto pegado sobrevive si Android recrea la app
    var pasted by rememberSaveable { mutableStateOf("") }
    var showPaste by rememberSaveable { mutableStateOf(false) }
    var pickError by remember { mutableStateOf<String?>(null) }
    val pickFile = rememberTextFilePicker { content ->
        when {
            content == null -> pickError = null // cancelado
            content.isBlank() -> pickError = "El archivo está vacío"
            else -> { pickError = null; onLicense(content) }
        }
    }
    StepCard(number = 2, title = "Carga tu licencia", subtitle = "Cuando recibas el archivo .lic, ábrelo aquí", modifier = modifier) {
        ActionButton(
            "Seleccionar archivo de licencia",
            background = ColmadoColors.Orange,
            height = 56,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            onClick = pickFile,
        )
        Text(
            if (showPaste) "Ocultar" else "¿Te la enviaron como texto? Pégala aquí",
            color = ColmadoColors.Blue,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { showPaste = !showPaste }
                .padding(8.dp),
        )
        AnimatedVisibility(showPaste) {
            Column {
                OutlinedTextField(
                    value = pasted,
                    onValueChange = { pasted = it },
                    placeholder = { Text("Pega aquí el contenido de la licencia") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White,
                        focusedBorderColor = ColmadoColors.Blue,
                        unfocusedBorderColor = Color(0xFFD5DFEF),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                ActionButton(
                    "Activar con el texto pegado",
                    background = if (pasted.isNotBlank()) ColmadoColors.Blue else Color(0xFFB9C7E0),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) { if (pasted.isNotBlank()) onLicense(pasted.trim()) }
            }
        }
        val message: Pair<String, Color>? = when {
            pickError != null -> pickError!! to Danger
            status is ActivationStatus.Checking -> "Verificando licencia…" to ColmadoColors.Blue
            status is ActivationStatus.Failed -> status.reason to Danger
            else -> null
        }
        if (message != null) {
            Text(
                message.first,
                color = message.second,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(message.second.copy(alpha = 0.1f))
                    .padding(12.dp),
            )
        }
        Text(
            "Puedes cerrar la app mientras esperas la licencia: al volver, este paso seguirá disponible.",
            color = Muted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
    }
}

@Composable
private fun StepCard(
    number: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(5.dp, shape)
            .clip(shape)
            .background(Color.White)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(ColmadoColors.Orange),
                contentAlignment = Alignment.Center,
            ) { Text("$number", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
            Column(Modifier.padding(start = 12.dp)) {
                Text(title, color = ColmadoColors.NavyText, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text(subtitle, color = Muted, fontSize = 13.sp)
            }
        }
        content()
    }
}

@Composable
private fun ActionButton(
    text: String,
    background: Color,
    modifier: Modifier = Modifier,
    height: Int = 48,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(height.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun SupportFooter(onSkip: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(Res.drawable.khronos_emblem), contentDescription = null, modifier = Modifier.height(30.dp))
            Column(Modifier.padding(start = 8.dp)) {
                Text("¿Aún no tienes licencia?", color = ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("Contacta con KHRONOS DeV", color = Muted, fontSize = 12.sp)
            }
        }
        if (onSkip != null) {
            Text(
                "Omitir (modo desarrollo)",
                color = Muted,
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSkip)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}
