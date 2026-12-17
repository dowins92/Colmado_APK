package com.example.colmado.licencias

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.licensing.DeviceCode
import com.example.colmado.licensing.License
import com.example.colmado.licensing.LicenseModule
import com.example.colmado.licensing.LicensePublicKey
import com.example.colmado.licensing.LicenseSigner
import com.example.colmado.ui.components.Awning
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.theme.ColmadoTheme
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val Success = Color(0xFF1FA34A)
private val Danger = Color(0xFFD93025)
private val Muted = Color(0xFF6B7A99)
private val Border = Color(0xFFD5DFEF)

@Composable
fun LicenciasApp(data: LicenciasData = remember { LicenciasData() }) {
    ColmadoTheme {
        var hasKeys by remember { mutableStateOf(data.hasKeys()) }
        Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
            TopBar(data, hasKeys)
            if (!hasKeys) {
                KeySetup(onCreate = { data.createKeysIfMissing(); hasKeys = true })
            } else {
                Generator(data)
            }
        }
    }
}

@Composable
private fun TopBar(data: LicenciasData, hasKeys: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(ColmadoColors.Navy).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Awning(Modifier.size(width = 64.dp, height = 22.dp))
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text("Colmado Licencias", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text("Generador de licencias · KHRONOS DeV", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        if (hasKeys) {
            val publicKey = data.publicKey()
            val matchesApp = publicKey == LicensePublicKey.VALUE
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (matchesApp) "● Clave de firma activa" else "● La clave no coincide con la de la app",
                    color = if (matchesApp) Color(0xFF6EE29A) else Color(0xFFFFB4A9),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text("Huella ${LicenseSigner.fingerprint(publicKey)}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(4.dp).background(ColmadoColors.Orange))
}

/** Primera ejecución: crear el par de claves. */
@Composable
private fun KeySetup(onCreate: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(Modifier.width(560.dp)) {
            Text("Configura la clave de firma", color = ColmadoColors.NavyText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "Colmado Licencias firma cada licencia con una clave privada que solo existe en este equipo. " +
                    "La app de Colmado lleva la clave pública para comprobar que la licencia es tuya.\n\n" +
                    "Guarda una copia de seguridad de la carpeta .colmado-licencias: si pierdes la clave privada, " +
                    "no podrás emitir licencias válidas para las versiones de la app ya instaladas.",
                color = ColmadoColors.NavyText,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            PrimaryButton("Generar claves", ColmadoColors.Orange, Modifier.fillMaxWidth(), onClick = onCreate)
        }
    }
}

@Composable
private fun Generator(data: LicenciasData) {
    var registry by remember { mutableStateOf(data.loadRegistry()) }
    val form = remember { FormState() }
    var result by remember { mutableStateOf<GeneratedResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun generate() {
        error = form.validationError()
        if (error != null) return
        val license = License(
            serial = LicenseSigner.newSerial(),
            deviceCode = DeviceCode.normalize(form.deviceCode),
            business = form.business.trim(),
            contact = form.contact.trim(),
            issuedOn = LocalDate.now().toString(),
            expiresOn = form.expiresOn.trim(),
            modules = form.modules,
        )
        val text = LicenseSigner.sign(license, data.privateKey())
        val file = saveDialog(defaultName(license)) ?: return
        runCatching { file.writeText(text) }.onFailure { error = "No se pudo guardar: ${it.message}"; return }
        data.append(
            IssuedLicense(license.serial, license.issuedOn, license.business, license.contact, license.deviceCode, license.expiresOn, license.modules, file.absolutePath)
        )
        registry = data.loadRegistry()
        result = GeneratedResult(license, text, file)
    }

    Row(Modifier.fillMaxSize().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.width(470.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LicenseForm(form, error, onGenerate = ::generate)
            result?.let { ResultCard(it, onNew = { result = null; form.clear() }) }
        }
        RegistryPanel(registry, Modifier.weight(1f).fillMaxHeight(), onRenew = { entry ->
            form.fillForRenewal(entry)
            result = null
            error = null
        })
    }
}

private class GeneratedResult(val license: License, val text: String, val file: File)

/** Estado del formulario de emisión. */
private class FormState {
    var deviceCode by mutableStateOf("")
    var business by mutableStateOf("")
    var contact by mutableStateOf("")
    var expiresOn by mutableStateOf(LocalDate.now().plusYears(1).toString())
    var modules by mutableStateOf(setOf(LicenseModule.Venta, LicenseModule.Almacen))

    val codeValid get() = DeviceCode.isValid(deviceCode)
    val expiryDate get() = runCatching { LocalDate.parse(expiresOn.trim()) }.getOrNull()

    fun validationError(): String? = when {
        !codeValid -> "El código de dispositivo no es válido. Revisa que esté bien copiado."
        business.isBlank() -> "Indica el nombre del negocio."
        modules.isEmpty() -> "Selecciona al menos un módulo."
        expiryDate == null -> "La fecha de expiración debe tener el formato AAAA-MM-DD."
        !expiryDate!!.isAfter(LocalDate.now()) -> "La fecha de expiración debe ser posterior a hoy."
        else -> null
    }

    fun clear() {
        deviceCode = ""; business = ""; contact = ""
        expiresOn = LocalDate.now().plusYears(1).toString()
        modules = setOf(LicenseModule.Venta, LicenseModule.Almacen)
    }

    /** Renovación: mismos datos y dispositivo; la nueva fecha cuenta desde la expiración anterior si aún no ha llegado. */
    fun fillForRenewal(entry: IssuedLicense) {
        deviceCode = entry.deviceCode
        business = entry.business
        contact = entry.contact
        modules = entry.modules
        val previous = runCatching { LocalDate.parse(entry.expiresOn) }.getOrNull()
        val base = if (previous != null && previous.isAfter(LocalDate.now())) previous else LocalDate.now()
        expiresOn = base.plusYears(1).toString()
    }
}

@Composable
private fun LicenseForm(form: FormState, error: String?, onGenerate: () -> Unit) {
    Card {
        Text("Nueva licencia", color = ColmadoColors.NavyText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)

        Field("Código de dispositivo", form.deviceCode, { form.deviceCode = it.uppercase() }, "CLM-XXXX-XXXX-XXXX-XXXX", mono = true)
        if (form.deviceCode.isNotBlank()) {
            Text(
                if (form.codeValid) "✓ Código válido: ${DeviceCode.normalize(form.deviceCode)}" else "✗ Código incorrecto (revisa los caracteres)",
                color = if (form.codeValid) Success else Danger,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Field("Negocio / cliente", form.business, { form.business = it }, "Colmado La Esquina")
        Field("Contacto (opcional)", form.contact, { form.contact = it }, "Teléfono o correo")

        Text("Módulos", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LicenseModule.entries.forEach { m ->
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                        form.modules = if (m in form.modules) form.modules - m else form.modules + m
                    }.padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        m in form.modules,
                        onCheckedChange = { form.modules = if (it) form.modules + m else form.modules - m },
                        colors = CheckboxDefaults.colors(checkedColor = ColmadoColors.Blue),
                    )
                    Text(m.label, color = ColmadoColors.NavyText, fontSize = 15.sp)
                }
            }
        }

        Text("Expiración", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("1 mes" to 1L, "3 meses" to 3L, "6 meses" to 6L, "1 año" to 12L, "2 años" to 24L).forEach { (label, months) ->
                val date = LocalDate.now().plusMonths(months).toString()
                Chip(label, selected = form.expiresOn == date) { form.expiresOn = date }
            }
        }
        Field("Fecha de expiración (AAAA-MM-DD)", form.expiresOn, { form.expiresOn = it }, "2027-12-31", mono = true)
        form.expiryDate?.let {
            Text(
                "Válida hasta el " + it.format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", java.util.Locale.forLanguageTag("es"))) + " (incluido)",
                color = Muted,
                fontSize = 13.sp,
            )
        }

        if (error != null) {
            Text(
                error,
                color = Danger,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Danger.copy(alpha = 0.1f)).padding(12.dp),
            )
        }
        PrimaryButton("Generar y guardar licencia", ColmadoColors.Orange, Modifier.fillMaxWidth(), onClick = onGenerate)
    }
}

@Composable
private fun ResultCard(result: GeneratedResult, onNew: () -> Unit) {
    var copied by remember { mutableStateOf(false) }
    Card(border = Success) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Success), contentAlignment = Alignment.Center) {
                Text("✓", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.padding(start = 12.dp)) {
                Text("Licencia generada", color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("${result.license.serial} · ${result.license.business}", color = Muted, fontSize = 13.sp)
            }
        }
        Text(result.file.absolutePath, color = ColmadoColors.NavyText, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        Text("Envía este archivo al cliente para que lo cargue en Colmado, o cópialo como texto.", color = Muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(if (copied) "¡Copiado!" else "Copiar como texto", if (copied) Success else ColmadoColors.Blue, Modifier.weight(1f)) {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(result.text), null)
                copied = true
            }
            PrimaryButton("Abrir carpeta", ColmadoColors.Navy, Modifier.weight(1f)) {
                runCatching { Desktop.getDesktop().open(result.file.parentFile) }
            }
        }
        Text(
            "Nueva licencia",
            color = ColmadoColors.Blue,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onNew).padding(8.dp),
        )
    }
}

/** Registro de licencias emitidas, con búsqueda y renovación. */
@Composable
private fun RegistryPanel(registry: List<IssuedLicense>, modifier: Modifier, onRenew: (IssuedLicense) -> Unit) {
    var query by remember { mutableStateOf("") }
    val today = LocalDate.now().toString()
    val filtered = registry.filter {
        val q = query.trim().lowercase()
        q.isEmpty() || listOf(it.business, it.contact, it.deviceCode, it.serial).any { f -> f.lowercase().contains(q) }
    }
    Card(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Licencias emitidas", color = ColmadoColors.NavyText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text("${registry.size} en total · ${registry.count { it.expiresOn >= today }} vigentes", color = Muted, fontSize = 13.sp)
            }
        }
        Field("Buscar por negocio, contacto, código o serie", query, { query = it }, "")
        if (filtered.isEmpty()) {
            Text(
                if (registry.isEmpty()) "Aún no has emitido ninguna licencia." else "Sin resultados.",
                color = Muted,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.serial }) { entry -> RegistryRow(entry, active = entry.expiresOn >= today, onRenew = { onRenew(entry) }) }
        }
    }
}

@Composable
private fun RegistryRow(entry: IssuedLicense, active: Boolean, onRenew: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Background).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.business, color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (active) "Vigente" else "Vencida",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(if (active) Success else Danger).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text("${entry.deviceCode}   ·   ${entry.serial}", color = Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Text(
                "Emitida ${entry.issuedOn} · Expira ${entry.expiresOn} · ${entry.modules.joinToString(" + ") { it.label }}" +
                    if (entry.contact.isNotBlank()) " · ${entry.contact}" else "",
                color = ColmadoColors.NavyText,
                fontSize = 13.sp,
            )
        }
        Text(
            "Renovar",
            color = ColmadoColors.Blue,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).border(BorderStroke(1.5.dp, ColmadoColors.Blue), RoundedCornerShape(10.dp))
                .clickable(onClick = onRenew).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

// ---- Piezas comunes ----

@Composable
private fun Card(modifier: Modifier = Modifier, border: Color? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(4.dp, shape)
            .clip(shape)
            .background(Color.White)
            .then(if (border != null) Modifier.border(BorderStroke(2.dp, border), shape) else Modifier)
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, placeholder: String, mono: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { if (placeholder.isNotEmpty()) Text(placeholder) },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default, fontSize = 15.sp),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ColmadoColors.Blue, unfocusedBorderColor = Border),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.White else ColmadoColors.NavyText,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) ColmadoColors.Blue else Color.White)
            .border(BorderStroke(1.dp, if (selected) ColmadoColors.Blue else Border), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun PrimaryButton(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

// ---- Archivos ----

private fun defaultName(license: License): String {
    val business = license.business.replace(Regex("[^A-Za-z0-9áéíóúñÁÉÍÓÚÑ]+"), "_").trim('_').take(40)
    val device = license.deviceCode.removePrefix("CLM-").replace("-", "")
    return "Colmado_${business}_$device.lic"
}

private fun saveDialog(name: String): File? {
    val dialog = FileDialog(null as Frame?, "Guardar licencia", FileDialog.SAVE)
    dialog.file = name
    dialog.isVisible = true
    val file = dialog.file ?: return null
    val chosen = File(dialog.directory, file)
    return if (chosen.name.endsWith(".lic")) chosen else File(chosen.parentFile, chosen.name + ".lic")
}
