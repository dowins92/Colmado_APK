package com.example.colmado.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.LocalDesktopShell
import com.example.colmado.data.CloudNet
import com.example.colmado.data.CloudService
import com.example.colmado.data.SyncSummary
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.rememberDeviceCode
import com.example.colmado.platform.rememberLicenseStore
import com.example.colmado.session.Session
import com.example.colmado.ui.theme.ColmadoColors

/** Nombre con el que este equipo figura en la nube. */
@Composable
internal fun cloudDeviceName(session: Session?): String =
    if (LocalDesktopShell.current) "PC" else session?.user?.name?.let { "Móvil de $it" } ?: "Móvil"

@Composable
internal fun rememberCloudService(db: ColmadoDatabase, session: Session?): CloudService {
    val code = rememberDeviceCode()
    val store = rememberLicenseStore()
    val name = cloudDeviceName(session)
    return remember(db, code, name) { CloudService(db, code, name, { store.loadLicenseText() }) }
}

/**
 * Copia de seguridad → En la nube: enlazar el negocio con la cuenta de la dueña (sube la copia
 * completa) y sincronizar. Con el negocio en la nube hay copia diaria y se puede ver y operar desde la web.
 */
@Composable
internal fun CloudCard(session: Session, db: ColmadoDatabase, businessName: String?) {
    val cloud = rememberCloudService(db, session)
    var tick by remember { mutableIntStateOf(0) }
    val url = remember(tick) { cloud.url() }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var relink by remember { mutableStateOf(false) }

    AdminCard {
        SectionTitle(
            "En la nube",
            "Guarda una copia diaria del negocio en Colmado en la nube, para recuperarlo si se pierde o se rompe el equipo. También podrás verlo y operarlo desde la web.",
        )
        notice?.let { Notice(it.first, it.second) }
        if (!CloudNet.supported) {
            Notice("La nube está disponible en la app de Android y en el PC.", true)
            return@AdminCard
        }
        if (url != null && !relink) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Negocio enlazado", color = Success, fontWeight = FontWeight.Bold)
                Text(url, color = ColmadoColors.NavyText, fontSize = 14.sp)
                val last = remember(tick) { cloud.lastSync() }
                Text(last?.let { "Último intercambio: ${formatDateTime(it)}" } ?: "Se sincroniza solo cada minuto mientras la app está abierta.", color = Muted, fontSize = 13.sp)
            }
            ActionButton(if (busy) "Sincronizando…" else "Sincronizar ahora", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = !busy) {
                busy = true; notice = null
                CloudNet.background {
                    val r = cloud.sync()
                    notice = summaryText(r) to !r.ok
                    busy = false; tick++
                }
            }
            TextLink("Enlazar con otra cuenta o dirección") { relink = true; notice = null }
        } else {
            CloudLinkForm(initialUrl = url ?: "", busy = busy, onCancel = if (relink) ({ relink = false }) else null) { u, email, pass, create ->
                busy = true; notice = null
                CloudNet.background {
                    notice = try {
                        val token = cloud.login(u, email, pass, create, session.user.name)
                        val rows = cloud.link(u, token, businessName ?: "Mi negocio", session.user.id)
                        relink = false
                        "Negocio enlazado: la nube guardó $rows registros. Desde ahora se sincroniza solo." to false
                    } catch (e: Exception) {
                        (e.message ?: "No se pudo enlazar") to true
                    }
                    busy = false; tick++
                }
            }
        }
    }
}

/** Dirección de la nube, correo y contraseña de la cuenta de la dueña. */
@Composable
internal fun CloudLinkForm(
    initialUrl: String,
    busy: Boolean,
    actionLabel: String = "Conectar con la nube",
    allowCreate: Boolean = true,
    onCancel: (() -> Unit)? = null,
    onSubmit: (url: String, email: String, password: String, createAccount: Boolean) -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Dirección de la nube", url, { url = it.trim() }, keyboard = KeyboardType.Uri)
        Field("Correo de la cuenta", email, { email = it.trim() }, keyboard = KeyboardType.Email)
        Field("Contraseña", password, { password = it }, secret = true, keyboard = KeyboardType.Password)
        if (allowCreate) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(create, { create = it }, colors = CheckboxDefaults.colors(checkedColor = ColmadoColors.Blue))
            Text("Aún no tengo cuenta: crearla", color = ColmadoColors.NavyText, fontSize = 14.sp)
        }
        val ready = url.length > 3 && email.contains('@') && password.length >= (if (create) 8 else 1)
        if (create && password.isNotEmpty() && password.length < 8) Text("La contraseña debe tener al menos 8 caracteres", color = Danger, fontSize = 13.sp)
        ActionButton(if (busy) "Conectando…" else actionLabel, Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = ready && !busy) {
            onSubmit(url, email, password, create)
        }
        onCancel?.let { TextLink("Cancelar", onClick = it) }
    }
}

internal fun summaryText(s: SyncSummary): String = when {
    !s.ok -> s.error ?: "No se pudo sincronizar"
    s.sent == 0 && s.received == 0 -> "Todo al día con la nube"
    else -> "Sincronizado: se enviaron ${s.sent} y se recibieron ${s.received} cambios"
}

/**
 * Mientras la app está abierta, cada minuto se intercambian cambios con la nube (si el negocio está
 * enlazado): lo que se hace desde la web llega solo, y lo de aquí queda a salvo.
 */
@Composable
@OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
fun CloudAutoSync(db: ColmadoDatabase, session: Session?) {
    val cloud = rememberCloudService(db, session)
    androidx.compose.runtime.LaunchedEffect(cloud) {
        if (!CloudNet.supported) return@LaunchedEffect
        val running = kotlin.concurrent.atomics.AtomicInt(0)
        kotlinx.coroutines.delay(5_000)
        while (true) {
            if (cloud.url() != null && running.compareAndSet(0, 1)) {
                CloudNet.background { try { cloud.sync() } catch (_: Exception) { } finally { running.store(0) } }
            }
            kotlinx.coroutines.delay(60_000)
        }
    }
}
