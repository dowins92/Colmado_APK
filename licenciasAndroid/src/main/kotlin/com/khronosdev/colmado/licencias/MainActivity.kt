package com.khronosdev.colmado.licencias

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.colmado.licensing.DeviceCode
import com.example.colmado.licensing.License
import com.example.colmado.licensing.LicenseModule
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.io.File
import java.security.PrivateKey
import java.time.LocalDate

private val Navy = Color(0xFF0B2A6B)
private val NavyText = Color(0xFF13285A)
private val Blue = Color(0xFF1F63D6)
private val Orange = Color(0xFFF5841F)
private val Muted = Color(0xFF6B7A99)
private val Danger = Color(0xFFD93025)
private val Success = Color(0xFF1FA34A)
private val Background = Color(0xFFF2F6FC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Que no se vean licencias ni el PIN en las capturas ni en «recientes»
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContent { MaterialTheme { LicenciasApp() } }
    }
}

@Composable
private fun LicenciasApp() {
    val context = LocalContext.current
    val vault = remember { KeyVault(context.applicationContext) }
    var hasKey by remember { mutableStateOf(vault.hasKey()) }
    var key by remember { mutableStateOf<PrivateKey?>(null) }
    Column(Modifier.fillMaxSize().background(Background)) {
        Column(Modifier.fillMaxWidth().background(Navy).statusBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text("Colmado Licencias", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text("Generador de licencias · KHRONOS DeV", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when {
                !hasKey -> ImportKey(vault) { hasKey = true }
                key == null -> Unlock(vault, onUnlocked = { key = it }, onForget = { vault.forget(); hasKey = false })
                else -> Generator(vault, key!!)
            }
        }
    }
}

// ------------------------------------------------------------------ Importar la clave

@Composable
private fun ImportKey(vault: KeyVault, onDone: () -> Unit) {
    var keyText by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        keyText = runCatching { context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }.getOrNull()
        error = if (keyText.isNullOrBlank()) "No se pudo leer el archivo" else null
    }
    Card {
        Title("Configura la clave de firma", "Se hace una sola vez. La clave queda cifrada en este móvil y protegida por tu PIN.")
        Step(1, "Elige el archivo clave_privada.txt (está en el PC, en la carpeta .colmado-licencias).")
        Big(if (keyText == null) "Elegir clave_privada.txt" else "Clave cargada ✓", if (keyText == null) Blue else Success) { picker.launch(arrayOf("*/*")) }
        Step(2, "Crea un PIN para abrir el generador (4 a 8 cifras).")
        PinField("PIN nuevo", pin) { pin = it }
        PinField("Repite el PIN", pin2) { pin2 = it }
        error?.let { Text(it, color = Danger, fontSize = 14.sp) }
        Big("Guardar y empezar", Orange, enabled = keyText != null && pin.length >= 4) {
            error = when {
                pin != pin2 -> "Los dos PIN no coinciden"
                else -> vault.import(keyText!!, pin).fold({ onDone(); null }, { it.message })
            }
        }
        Text("Después borra la copia de clave_privada.txt de las Descargas de este móvil.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun Unlock(vault: KeyVault, onUnlocked: (PrivateKey) -> Unit, onForget: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var forgetting by remember { mutableStateOf(false) }
    Card {
        Title("Introduce tu PIN", "Para firmar licencias hay que desbloquear la clave.")
        PinField("PIN", pin) { pin = it; error = null }
        error?.let { Text(it, color = Danger, fontSize = 14.sp) }
        Big("Desbloquear", Orange, enabled = pin.length >= 4) {
            vault.unlock(pin).fold({ onUnlocked(it) }, { error = it.message; pin = "" })
        }
        if (!forgetting) Text("¿Olvidaste el PIN?", color = Blue, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { forgetting = true })
        else {
            Text("Se borrará la clave de este móvil y tendrás que importarla otra vez desde el PC. Las licencias ya emitidas siguen valiendo.", color = Muted, fontSize = 13.sp)
            Big("Borrar la clave de este móvil", Danger) { onForget() }
        }
    }
}

// ------------------------------------------------------------------ Generar

@Composable
private fun Generator(vault: KeyVault, key: PrivateKey) {
    val context = LocalContext.current
    val registry = remember { Registry(context) }
    var history by remember { mutableStateOf(registry.load()) }
    var code by remember { mutableStateOf("") }
    var business by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var expires by remember { mutableStateOf(LocalDate.now().plusYears(1)) }
    var modules by remember { mutableStateOf(setOf(LicenseModule.Venta, LicenseModule.Almacen)) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<License, String>?>(null) }
    /** Dónde se guardó la copia en Descargas (o el error si no se pudo). */
    var saved by remember { mutableStateOf<Result<String>?>(null) }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents ?: return@rememberLauncherForActivityResult
        code = text.removePrefix("COLMADO:DISPOSITIVO:").trim()
        error = if (DeviceCode.isValid(code)) null else "Ese QR no es un código de dispositivo de Colmado"
    }

    result?.let { (license, text) ->
        Card {
            Title("Licencia generada ✓", "${license.serial} · ${license.business}")
            Text("Dispositivo ${license.deviceCode}\nVence el ${license.expiresOn}", color = NavyText, fontSize = 14.sp)
            saved?.let { s ->
                Text(
                    s.fold({ "✓ Guardada en $it" }, { "No se pudo guardar en Descargas: ${it.message}" }),
                    color = if (s.isSuccess) Success else Danger, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                )
            }
            Big("Enviar al cliente (WhatsApp, Telegram…)", Success) { shareLicense(context, license, text) }
            Big("Copiar como texto", Blue) {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Licencia Colmado", text))
            }
            Text("El cliente la carga en Colmado con «Seleccionar archivo de licencia» o pegándola como texto.", color = Muted, fontSize = 12.sp)
            Big("Nueva licencia", Orange) { result = null; code = ""; business = ""; contact = ""; expires = LocalDate.now().plusYears(1) }
        }
        return
    }

    Card {
        Title("Nueva licencia", null)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                code, { code = it.uppercase().take(32); error = null }, Modifier.weight(1f), singleLine = true,
                label = { Text("Código del dispositivo") }, placeholder = { Text("CLM-XXXX-XXXX-XXXX-XXXX") },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            )
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(Blue).clickable {
                    scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Apunta al QR de la pantalla de activación de Colmado").setBeepEnabled(true).setOrientationLocked(false))
                }.padding(horizontal = 14.dp, vertical = 16.dp),
            ) { Text("QR", color = Color.White, fontWeight = FontWeight.Bold) }
        }
        if (code.isNotBlank()) Text(
            if (DeviceCode.isValid(code)) "Código correcto ✓" else "El código no es válido: revisa que esté bien copiado",
            color = if (DeviceCode.isValid(code)) Success else Danger, fontSize = 13.sp,
        )
        OutlinedTextField(business, { business = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nombre del negocio") })
        OutlinedTextField(contact, { contact = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Contacto (teléfono, nombre…)") })
        Text("Módulos", color = NavyText, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LicenseModule.entries.forEach { m -> Chip(m.label, m in modules) { modules = if (m in modules) modules - m else modules + m } }
        }
        Text("Vence el $expires", color = NavyText, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf<Pair<String, LocalDate>>(
                "1 semana" to LocalDate.now().plusWeeks(1),
                "1 mes" to LocalDate.now().plusMonths(1), "3 meses" to LocalDate.now().plusMonths(3),
                "6 meses" to LocalDate.now().plusMonths(6), "1 año" to LocalDate.now().plusYears(1), "2 años" to LocalDate.now().plusYears(2),
            ).forEach { (label, date) ->
                Chip(label, expires == date) { expires = date }
            }
        }
        error?.let { Text(it, color = Danger, fontSize = 14.sp) }
        Big("Generar licencia", Orange) {
            error = when {
                !DeviceCode.isValid(code) -> "El código del dispositivo no es válido"
                business.isBlank() -> "Indica el nombre del negocio"
                modules.isEmpty() -> "Elige al menos un módulo"
                else -> null
            }
            if (error != null) return@Big
            val license = License(KeyVault.newSerial(), DeviceCode.normalize(code), business.trim(), contact.trim(), LocalDate.now().toString(), expires.toString(), modules)
            val text = vault.signLicense(license, key)
            registry.add(license)
            history = registry.load()
            // Copia en Descargas › Colmado Licencias, además de poder enviarla
            saved = saveToDownloads(context, license, text)
            result = license to text
        }
    }

    if (history.isNotEmpty()) Card {
        val today = LocalDate.now().toString()
        Title("Licencias emitidas", "${history.size} en total · ${history.count { it.expiresOn >= today }} vigentes")
        history.take(50).forEach { l ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Background).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.business, color = NavyText, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (l.expiresOn >= today) "vence ${l.expiresOn}" else "vencida", color = if (l.expiresOn >= today) Success else Danger, fontSize = 12.sp)
                }
                Text(l.deviceCode, color = Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                Text("Renovar", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp).clickable {
                    code = l.deviceCode; business = l.business; contact = l.contact; modules = l.modules
                    val prev = runCatching { LocalDate.parse(l.expiresOn) }.getOrNull()
                    expires = (if (prev != null && prev.isAfter(LocalDate.now())) prev else LocalDate.now()).plusYears(1)
                })
            }
        }
    }
}

/** «Colmado_Bodega_Ana_ZCY0.lic»: el negocio y el final del código del dispositivo. */
private fun licenseFileName(license: License) =
    "Colmado_" + license.business.replace(Regex("[^A-Za-z0-9áéíóúñÁÉÍÓÚÑ]+"), "_").trim('_').take(40) + "_" +
        license.deviceCode.takeLast(4) + ".lic"

/**
 * Guarda una copia del .lic en Descargas › Colmado Licencias. En Android 10 o más no hace falta
 * ningún permiso (MediaStore); en versiones anteriores se escribe directamente en la carpeta.
 * Devuelve la ruta visible para el usuario.
 */
private fun saveToDownloads(context: Context, license: License, text: String): Result<String> = runCatching {
    val name = licenseFileName(license)
    val folder = "Colmado Licencias"
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/" + folder)
            put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("el sistema no dejó crear el archivo")
        try {
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: error("no se pudo escribir el archivo")
            resolver.update(uri, android.content.ContentValues().apply { put(android.provider.MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        // Si ya existía uno con el mismo nombre, Android le añade « (1)»: se muestra el nombre real
        val real = resolver.query(uri, arrayOf(android.provider.MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: name
        "Descargas/$folder/$real"
    } else {
        @Suppress("DEPRECATION")
        val dir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), folder).apply { mkdirs() }
        var file = File(dir, name)
        var n = 1
        while (file.exists()) file = File(dir, name.removeSuffix(".lic") + " ($n).lic").also { n++ }
        file.writeText(text)
        "Descargas/$folder/${file.name}"
    }
}

private fun shareLicense(context: Context, license: License, text: String) {
    val dir = File(context.cacheDir, "licencias").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, licenseFileName(license)).apply { writeText(text) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.archivos", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "Licencia de Colmado para ${license.business} (vence el ${license.expiresOn}).")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Enviar licencia"))
}

/** Registro de las licencias emitidas desde este móvil (sin datos secretos). */
private class Registry(context: Context) {
    private val file = File(context.filesDir, "registro.csv")

    fun load(): List<License> = if (!file.isFile) emptyList() else file.readLines().mapNotNull { line ->
        val c = line.split(';')
        if (c.size < 7) null else License(c[0], c[4], c[2], c[3], c[1], c[5],
            c[6].split(',').mapNotNull { n -> LicenseModule.entries.firstOrNull { it.name == n } }.toSet())
    }.sortedByDescending { it.issuedOn + it.serial }

    fun add(l: License) {
        fun clean(s: String) = s.replace(';', ',').replace('\n', ' ')
        file.appendText(listOf(l.serial, l.issuedOn, clean(l.business), clean(l.contact), l.deviceCode, l.expiresOn, l.modules.joinToString(",") { it.name }).joinToString(";") + "\n")
    }
}

// ------------------------------------------------------------------ Piezas

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun Title(text: String, subtitle: String?) {
    Column {
        Text(text, color = NavyText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        subtitle?.let { Text(it, color = Muted, fontSize = 13.sp) }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.clip(RoundedCornerShape(50)).background(Blue).padding(horizontal = 9.dp, vertical = 3.dp)) {
            Text("$n", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = NavyText, fontSize = 14.sp)
    }
}

@Composable
private fun PinField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { onChange(it.filter(Char::isDigit).take(8)) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label) }, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
}

@Composable
private fun Big(text: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp))
            .background(if (enabled) color else color.copy(alpha = 0.4f)).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (selected) Color.White else NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) Orange else Background)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
