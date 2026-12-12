package com.example.colmado.ui.login

import com.example.colmado.PlatformBackHandler
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.platform.ShopGuestController
import com.example.colmado.platform.ShopGuestStatus
import com.example.colmado.ui.components.AdminIcon
import com.example.colmado.ui.components.AdminIconArt
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.theme.ColmadoColors


/**
 * Primer inicio, tras activar la licencia: importar los datos del negocio desde el móvil de la
 * dueña (móviles de las vendedoras) o configurar un negocio nuevo desde cero (crea el administrador).
 */
@Composable
fun SetupChoiceScreen(businessName: String?, onImport: () -> Unit, onFromScratch: () -> Unit, onRestore: () -> Unit = {}) {
    SetupScaffold("¿Cómo quieres empezar?", businessName ?: "Primer inicio de Colmado") {
        ChoiceCard(
            icon = AdminIcon.Sync,
            title = "Importar datos",
            text = "Para el móvil de una vendedora: la dueña abre la tienda en su móvil y se escanea su código. Llegan los usuarios, productos, precios y existencias.",
            accent = ColmadoColors.Blue,
            onClick = onImport,
        )
        ChoiceCard(
            icon = AdminIcon.Users,
            title = "Configurar un negocio desde cero",
            text = "Para el móvil de la dueña: se crea el administrador y se empieza con el negocio vacío.",
            accent = ColmadoColors.Orange,
            onClick = onFromScratch,
        )
        ChoiceCard(
            icon = AdminIcon.Backup,
            title = "Restaurar una copia de seguridad",
            text = "Si se perdió o se cambió el móvil: se recupera todo el negocio desde una copia guardada (WhatsApp, Telegram…).",
            accent = ColmadoColors.NavyText,
            onClick = onRestore,
        )
    }
}

/** «Importar datos»: escanea el QR de la tienda abierta y se une al negocio. */
@Composable
fun JoinBusinessScreen(guest: ShopGuestController?, onJoined: () -> Unit, onBack: () -> Unit) {
    var name by remember { mutableStateOf("Móvil de venta") }
    val status = guest?.state?.value?.status
    LaunchedEffect(status) {
        if (status is ShopGuestStatus.Joined || status is ShopGuestStatus.Connected) onJoined()
    }
    SetupScaffold("Importar datos", "Desde el móvil de la dueña") {
        Column(
            Modifier.fillMaxWidth().shadow(5.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(Color.White).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (guest == null) {
                Text("Importar datos solo está disponible en Android.", color = ColmadoColors.NavyText)
                return@Column
            }
            Step(1, "En el móvil de la dueña: Administración → Sincronizar móviles → Abrir tienda.")
            Step(2, "Pon un nombre a este móvil y pulsa «Escanear código».")
            Step(3, "Apunta la cámara al código. Si Android pregunta si conectar al Wi-Fi de la tienda, acepta.")
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(30) },
                label = { Text("Nombre de este móvil") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ColmadoColors.Blue, unfocusedBorderColor = Color(0xFFD5DFEF)),
                modifier = Modifier.fillMaxWidth(),
            )
            when (status) {
                is ShopGuestStatus.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = ColmadoColors.Blue, strokeWidth = 3.dp)
                    Text(status.step, color = ColmadoColors.NavyText, modifier = Modifier.padding(start = 12.dp))
                }
                is ShopGuestStatus.Failed -> Text(
                    status.message, color = Danger, fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Danger.copy(alpha = 0.08f)).padding(10.dp),
                )
                else -> {}
            }
            val busy = status is ShopGuestStatus.Working
            Text(
                "Escanear código",
                color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (busy || name.isBlank()) ColmadoColors.Orange.copy(alpha = 0.4f) else ColmadoColors.Orange)
                    .clickable(enabled = !busy && name.isNotBlank()) { guest.scanAndJoin(name.trim()) }
                    .padding(vertical = 15.dp),
            )
        }
        Text(
            "Volver",
            color = ColmadoColors.Blue, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                guest?.disconnect(); onBack()
            }.padding(10.dp),
        )
    }
}

@Composable
private fun SetupScaffold(title: String, subtitle: String, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandBanner(title, subtitle)
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { content() }
        }
    }
}

@Composable
private fun ChoiceCard(icon: AdminIcon, title: String, text: String, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().shadow(6.dp, shape, spotColor = accent).clip(shape).background(Color.White).clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AdminIconArt(icon, Modifier.size(56.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, color = ColmadoColors.NavyText, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Text(text, color = Muted, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Box(Modifier.size(40.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
            Chevron(Modifier.size(20.dp))
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(ColmadoColors.Blue), contentAlignment = Alignment.Center) {
            Text("$n", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Text(text, color = ColmadoColors.NavyText, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 10.dp))
    }
}

/**
 * «Restaurar una copia» en el primer inicio (móvil nuevo tras un accidente): se elige la copia y
 * se teclea el PIN del administrador que hay en ella; luego la app se reinicia con esos datos.
 */
@Composable
fun RestoreFirstRunScreen(onBack: () -> Unit, onCloud: (() -> Unit)? = null) {
    val backups = com.example.colmado.data.rememberDatabaseBackups()
    var picked by remember { mutableStateOf<com.example.colmado.data.BackupSummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var askPin by remember { mutableStateOf(false) }
    PlatformBackHandler(onBack = onBack)
    SetupScaffold("Restaurar una copia", "Recupera tu negocio en este móvil") {
        if (!backups.supported) Text("Restaurar copias solo está disponible en Android.", color = ColmadoColors.NavyText)
        Step(1, "Guarda en este móvil el archivo de la copia (por ejemplo, descárgalo del chat de WhatsApp o Telegram donde lo enviaste).")
        Step(2, "Elígelo y escribe el PIN del administrador de esa copia.")
        val s = picked
        if (s == null) {
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(ColmadoColors.Orange)
                    .clickable(enabled = backups.supported) { error = null; backups.pick { r -> r.fold({ picked = it }, { error = it.message }) } },
                contentAlignment = Alignment.Center,
            ) { Text("Elegir la copia", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
            // Copias que Colmado guardó solo antes de reiniciar o restaurar: deshacen un reinicio por error
            val automatic = remember { backups.safetyCopies() }
            if (automatic.isNotEmpty()) {
                Text("O recupera una copia automática de este equipo:", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                automatic.forEach { c ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
                            .clickable { error = null; backups.pickSafetyCopy(c).fold({ picked = it }, { error = it.message }) }.padding(16.dp),
                    ) {
                        Text(c.reason, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Guardada el ${com.example.colmado.platform.formatDateTime(c.savedAt)}", color = Muted, fontSize = 14.sp)
                    }
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Copia del negocio de ${s.adminName}", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                Text("${s.products} productos · ${s.sales} ventas · ${s.users} usuarios", color = Muted, fontSize = 14.sp)
                s.lastActivity?.let { Text("Último movimiento: ${com.example.colmado.platform.formatDateTime(it)}", color = Muted, fontSize = 14.sp) }
            }
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(ColmadoColors.Blue).clickable { error = null; askPin = true },
                contentAlignment = Alignment.Center,
            ) { Text("Restaurar esta copia", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
            Text("Elegir otra", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { picked = null })
        }
        if (onCloud != null && com.example.colmado.data.CloudNet.supported) {
            Text("¿El negocio estaba enlazado con Colmado en la nube?", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(ColmadoColors.Blue).clickable(onClick = onCloud),
                contentAlignment = Alignment.Center,
            ) { Text("Recuperar desde la nube", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
        }
        error?.let { Text(it, color = Color(0xFFD93025), fontSize = 14.sp, textAlign = TextAlign.Center) }
        Text("Volver", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onBack).padding(10.dp))
    }
    val s = picked
    if (askPin && s != null) com.example.colmado.ui.admin.PinDialog(
        title = "PIN de ${s.adminName}",
        check = { pin -> s.acceptsAdminPin(pin) },
        onDismiss = { askPin = false },
    ) {
        askPin = false
        backups.restorePicked().onFailure { error = it.message ?: "No se pudo restaurar" }
    }
}

/**
 * «Recuperar desde la nube» en el primer inicio: la dueña entra con su cuenta, elige el negocio y
 * la copia (o cómo está ahora en la nube) y el equipo recibe todo el negocio. Después se entra con el PIN.
 */
@Composable
fun CloudRestoreScreen(db: com.example.colmado.db.ColmadoDatabase, onRestored: () -> Unit, onBack: () -> Unit) {
    val cloud = com.example.colmado.ui.admin.rememberCloudService(db, null)
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf<String?>(null) }
    var businesses by remember { mutableStateOf<List<com.example.colmado.data.CloudBusiness>>(emptyList()) }
    var business by remember { mutableStateOf<com.example.colmado.data.CloudBusiness?>(null) }
    var copies by remember { mutableStateOf<List<com.example.colmado.data.CloudBackup>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val bg = com.example.colmado.data.CloudNet::background

    fun choose(b: com.example.colmado.data.CloudBusiness) {
        business = b; copies = null; busy = true; error = null
        bg { try { copies = cloud.backups(url, token!!, b.id) } catch (e: Exception) { error = e.message }; busy = false }
    }

    fun restore(backupId: String?) {
        val b = business ?: return
        busy = true; error = null
        bg {
            val r = try { cloud.restore(url, token!!, b.id, backupId) } catch (e: Exception) { com.example.colmado.data.ApplyResult(0, 0, 0, e.message) }
            busy = false
            if (r.ok) onRestored() else error = r.error ?: "No se pudo recuperar el negocio"
        }
    }

    PlatformBackHandler(onBack = onBack)
    SetupScaffold("Recuperar desde la nube", "Tu negocio, tal como lo guardó Colmado en la nube") {
        when {
            token == null -> {
                Step(1, "Entra con el correo y la contraseña de la cuenta con la que enlazaste el negocio.")
                com.example.colmado.ui.admin.CloudLinkForm(initialUrl = "", busy = busy, actionLabel = "Entrar", allowCreate = false) { u, email, pass, _ ->
                    busy = true; error = null
                    bg {
                        try {
                            val t = cloud.login(u, email, pass, createAccount = false)
                            val list = cloud.businesses(u, t)
                            url = u; businesses = list; token = t
                            if (list.size == 1) choose(list.single()) else busy = false
                            if (list.isEmpty()) error = "Esta cuenta no tiene negocios enlazados con la nube"
                        } catch (e: Exception) {
                            error = e.message; busy = false
                        }
                    }
                }
            }
            business == null -> {
                Step(2, "Elige el negocio.")
                businesses.forEach { b ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).clickable { choose(b) }.padding(16.dp)) {
                        Text(b.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${b.devices} equipos", color = Muted, fontSize = 14.sp)
                    }
                }
            }
            else -> {
                val b = business!!
                Text(b.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                Step(3, "Elige desde dónde recuperarlo. Lo normal es cómo está ahora en la nube; una copia de un día anterior sirve si después se borraron datos por error.")
                Box(
                    Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(if (busy) ColmadoColors.Blue.copy(alpha = 0.4f) else ColmadoColors.Blue)
                        .clickable(enabled = !busy) { restore(null) },
                    contentAlignment = Alignment.Center,
                ) { Text(if (busy) "Recuperando…" else "Recuperar cómo está ahora", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
                val list = copies
                if (list == null && busy) CircularProgressIndicator(color = ColmadoColors.Blue)
                if (!list.isNullOrEmpty()) {
                    Text("O una copia guardada:", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    list.take(15).forEach { c ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).clickable(enabled = !busy) { restore(c.id) }.padding(16.dp)) {
                            Text(com.example.colmado.platform.formatDateTime(c.atMillis), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text((if (c.daily) "Copia diaria" else "Copia manual") + " · ${c.rows} registros", color = Muted, fontSize = 14.sp)
                        }
                    }
                }
                if (businesses.size > 1) Text("Elegir otro negocio", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { business = null; copies = null })
            }
        }
        error?.let { Text(it, color = Color(0xFFD93025), fontSize = 14.sp, textAlign = TextAlign.Center) }
        Text("Volver", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onBack).padding(10.dp))
    }
}
