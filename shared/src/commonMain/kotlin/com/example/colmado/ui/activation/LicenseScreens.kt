package com.example.colmado.ui.activation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.licensing.Dates
import com.example.colmado.licensing.LicenseModule
import com.example.colmado.licensing.LicenseState
import com.example.colmado.ui.components.ClockIcon
import com.example.colmado.ui.theme.ColmadoColors

private val Danger = Color(0xFFD93025)
private val Warning = Color(0xFFE08A00)
private val Muted = Color(0xFF6B7A99)

/** Bloqueo cuando se detecta que la fecha del dispositivo se ha atrasado. */
@Composable
fun ClockTamperedScreen(state: LicenseState.ClockTampered?, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().background(ColmadoColors.Navy).padding(28.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Warning), contentAlignment = Alignment.Center) {
                ClockIcon(Modifier.size(40.dp))
            }
            Text("Revisa la fecha del dispositivo", color = ColmadoColors.NavyText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text(
                buildString {
                    append("La fecha del dispositivo parece incorrecta")
                    if (state != null) append(": indica el ${Dates.format(state.today)}, pero Colmado ya se usó el ${Dates.format(state.lastSeen)}")
                    append(".\n\nActiva \"Fecha y hora automáticas\" en los ajustes del teléfono y vuelve a intentarlo.")
                },
                color = ColmadoColors.NavyText,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                textAlign = TextAlign.Center,
            )
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Orange).clickable(onClick = onRetry),
                contentAlignment = Alignment.Center,
            ) { Text("Reintentar", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Aviso de licencia próxima a vencer o ya vencida (solo lectura). */
@Composable
fun LicenseNoticeDialog(state: LicenseState, onRenew: () -> Unit, onDismiss: () -> Unit) {
    val expired = state is LicenseState.Expired
    val title = if (expired) "Licencia vencida" else "Tu licencia vence pronto"
    val body = when (state) {
        is LicenseState.Expired ->
            "Tu licencia venció el ${Dates.format(state.license.expiresOn)}.\n\nColmado queda en modo solo lectura: " +
                "puedes consultar tu información, pero no registrar ventas. Contacta con KHRONOS DeV para renovarla."
        is LicenseState.Active -> {
            val days = when (state.daysLeft) { 0 -> "hoy"; 1 -> "mañana"; else -> "en ${state.daysLeft} días" }
            "Tu licencia vence $days (${Dates.format(state.license.expiresOn)}).\n\nContacta con KHRONOS DeV para renovarla y evitar interrupciones."
        }
        else -> ""
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        icon = {
            Box(Modifier.size(52.dp).clip(CircleShape).background(if (expired) Danger else Warning), contentAlignment = Alignment.Center) {
                ClockIcon(Modifier.size(30.dp))
            }
        },
        title = { Text(title, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center) },
        text = { Text(body, color = ColmadoColors.NavyText, fontSize = 15.sp, lineHeight = 21.sp) },
        confirmButton = {
            Text(
                "Cargar nueva licencia",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(ColmadoColors.Orange).clickable(onClick = onRenew)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (expired) "Continuar en solo lectura" else "Más tarde", color = Muted) }
        },
    )
}

/** El usuario no tiene permiso para lo que intenta abrir. */
@Composable
fun AccessDeniedDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Acceso restringido", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = { Text(message, color = ColmadoColors.NavyText, fontSize = 15.sp) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Entendido") } },
    )
}

/** La licencia no incluye el módulo que se intenta abrir. */
@Composable
fun ModuleNotLicensedDialog(module: LicenseModule, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("${module.label} no incluido", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Text(
                "Tu licencia no incluye el módulo ${module.label}. Contacta con KHRONOS DeV si quieres ampliarla.",
                color = ColmadoColors.NavyText,
                fontSize = 15.sp,
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Entendido") } },
    )
}
