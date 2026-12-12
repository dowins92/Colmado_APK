package com.example.colmado.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.BackupSummary
import com.example.colmado.data.ExportedBackup
import com.example.colmado.data.SyncEngine
import com.example.colmado.data.UserService
import com.example.colmado.data.rememberDatabaseBackups
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.session.Session
import com.example.colmado.ui.login.PinDots
import com.example.colmado.ui.login.PinPad
import com.example.colmado.ui.theme.ColmadoColors


private enum class PinFor { Export, Restore }

/**
 * Administración → Copia de seguridad: exportar toda la base de datos a un archivo y enviarlo
 * (WhatsApp, Telegram…), o restaurarla desde una copia. Las dos acciones piden el PIN.
 */
@Composable
fun BackupScreen(session: Session, users: UserService, db: ColmadoDatabase, onBack: () -> Unit) {
    val backups = rememberDatabaseBackups()
    var askPin by remember { mutableStateOf<PinFor?>(null) }
    var exported by remember { mutableStateOf<ExportedBackup?>(null) }
    var picked by remember { mutableStateOf<BackupSummary?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    val currentBusiness = remember { db.settingsQueries.get(SyncEngine.KEY_BUSINESS_ID).executeAsOneOrNull() }

    AdminScaffold("Copia de seguridad", onBack) {
        notice?.let { Notice(it.first, it.second) }
        if (!backups.supported) Notice("Las copias de seguridad están disponibles en la app de Android.", true)

        CloudCard(session, db, com.example.colmado.licensing.LocalLicenseAccess.current.license?.business)

        AdminCard {
            SectionTitle("Exportar", "Guarda todo el negocio en un archivo: productos, existencias, ventas, clientes, usuarios y ajustes.")
            ActionButton("Crear copia de seguridad", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = backups.supported) {
                notice = null; askPin = PinFor.Export
            }
            exported?.let { b ->
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Copia lista", color = Success, fontWeight = FontWeight.Bold)
                    Text(b.fileName, color = ColmadoColors.NavyText, fontSize = 14.sp)
                    Text("${sizeText(b.sizeBytes)} · ${b.summary.products} productos · ${b.summary.sales} ventas", color = Muted, fontSize = 13.sp)
                }
                ActionButton(backups.shareLabel, Modifier.fillMaxWidth(), color = Success) { backups.share(b) }
                Text("Guárdala fuera de este móvil (en un chat contigo misma, en otro móvil o en la nube).", color = Muted, fontSize = 12.sp)
            }
        }

        AdminCard {
            SectionTitle("Restaurar", "Si se perdieron o dañaron los datos: reemplaza todo lo de este móvil por una copia.")
            if (picked == null) {
                ActionButton("Elegir una copia…", Modifier.fillMaxWidth(), enabled = backups.supported) { notice = null; askPin = PinFor.Restore }
            }
            picked?.let { s ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Copia elegida", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    Line("Administrador", s.adminName)
                    Line("Productos", s.products.toString())
                    Line("Ventas", s.sales.toString())
                    Line("Usuarios", s.users.toString())
                    Line("Último movimiento", s.lastActivity?.let { formatDateTime(it) } ?: "—")
                }
                if (s.businessId != null && currentBusiness != null && s.businessId != currentBusiness) {
                    Notice("Esta copia es de otro negocio (o de antes de configurar este móvil). Si restauras, este móvil pasará a ser de ese negocio.", true)
                }
                Text(
                    "Todo lo que hay ahora en este móvil se reemplazará por la copia. Antes se guarda una copia automática de lo actual. La app se reiniciará.",
                    color = Danger, fontSize = 13.sp,
                )
                ActionButton("Restaurar esta copia", Modifier.fillMaxWidth(), color = Danger) { confirmRestore = true }
                TextButton(onClick = { picked = null }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Elegir otra") }
            }
        }
    }

    askPin?.let { purpose ->
        PinDialog(
            title = if (purpose == PinFor.Export) "PIN para exportar" else "PIN para restaurar",
            check = { pin -> users.login(session.user.id, pin) != null },
            onDismiss = { askPin = null },
        ) {
            askPin = null
            when (purpose) {
                PinFor.Export -> backups.export().fold(
                    { b ->
                        exported = b
                        users.audit(session.user.id, "BACKUP_EXPORTED", b.fileName)
                        backups.share(b)
                    },
                    { notice = (it.message ?: "No se pudo crear la copia") to true },
                )
                PinFor.Restore -> backups.pick { r ->
                    r.fold({ picked = it }, { notice = (it.message ?: "No se pudo leer la copia") to true })
                }
            }
        }
    }
    if (confirmRestore) AlertDialog(
        onDismissRequest = { confirmRestore = false },
        containerColor = Color.White,
        title = { Text("¿Restaurar la copia?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = { Text("Se reemplazarán todos los datos de este móvil. Esta acción no se puede deshacer desde la app.", color = ColmadoColors.NavyText) },
        confirmButton = {
            TextButton(onClick = {
                confirmRestore = false
                users.audit(session.user.id, "BACKUP_RESTORE_STARTED")
                backups.restorePicked().onFailure { notice = (it.message ?: "No se pudo restaurar") to true }
            }) { Text("Restaurar", color = Danger, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancelar") } },
    )
}

/** Pide el PIN del usuario con el teclado numérico de la app. */
@Composable
internal fun PinDialog(title: String, check: (String) -> Boolean, onDismiss: () -> Unit, onOk: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var errorKey by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text(title, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PinDots(pin.length, 6, errorKey)
                Text(error ?: " ", color = Danger, fontSize = 13.sp)
                PinPad(
                    onDigit = { d -> if (pin.length < 6) { pin += d; error = null } },
                    onDelete = { pin = pin.dropLast(1) },
                    onConfirm = {
                        if (check(pin)) onOk() else { pin = ""; errorKey++; error = "El PIN no es correcto" }
                    },
                    confirmEnabled = pin.length >= 4,
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun sizeText(bytes: Long): String = when {
    bytes >= 1_048_576 -> "${bytes / 1_048_576}.${(bytes % 1_048_576) * 10 / 1_048_576} MB"
    else -> "${(bytes + 1023) / 1024} KB"
}
