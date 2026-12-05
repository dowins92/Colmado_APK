package com.example.colmado.ui.admin

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.colmado.data.UserService
import com.example.colmado.data.rememberDatabaseBackups
import com.example.colmado.session.Session
import com.example.colmado.ui.theme.ColmadoColors

/**
 * Administración → Reiniciar la app: deja Colmado como recién instalada (borra todos los datos
 * del negocio de este móvil). Pide el PIN del administrador y una confirmación.
 */
@Composable
fun ResetScreen(session: Session, users: UserService, onBack: () -> Unit) {
    val backups = rememberDatabaseBackups()
    var askPin by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AdminScaffold("Reiniciar la app", onBack) {
        AdminCard {
            SectionTitle("Borrar todo y empezar de cero", "Deja Colmado en este móvil como recién instalada.")
            Text("Se borrará de este móvil:", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
            Text("• Productos, existencias, entradas y salidas\n• Ventas, devoluciones, cajas y clientes (con lo fiado)\n• Usuarios, monedas, áreas y ajustes\n• El enlace con la tienda", color = ColmadoColors.NavyText, fontSize = 14.sp)
            Text("Se conserva la licencia de este móvil. Antes de borrar se guarda una copia automática por si acaso.", color = Muted, fontSize = 13.sp)
            Text(
                "Si quieres conservar los datos, haz antes una copia de seguridad y envíatela (Administración → Copia de seguridad).",
                color = Danger, fontSize = 13.sp,
            )
            if (!backups.supported) Notice("Disponible en la app de Android.", true)
            Notice(error, true)
            ActionButton("Reiniciar la app", Modifier.fillMaxWidth(), color = Danger, enabled = backups.supported) { error = null; askPin = true }
        }
    }

    if (askPin) PinDialog(
        title = "PIN del administrador",
        check = { pin -> users.login(session.user.id, pin) != null },
        onDismiss = { askPin = false },
    ) { askPin = false; confirm = true }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = Color.White,
        title = { Text("¿Borrar todo?", color = Danger, fontWeight = FontWeight.ExtraBold) },
        text = {
            Text(
                "Se borrarán todos los datos del negocio de este móvil y la app se reiniciará como recién instalada. Esto no se puede deshacer desde la app.",
                color = ColmadoColors.NavyText,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                users.audit(session.user.id, "APP_RESET")
                backups.resetAll().onFailure { error = it.message ?: "No se pudo reiniciar" }
            }) { Text("Sí, borrar todo", color = Danger, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
    )
}
