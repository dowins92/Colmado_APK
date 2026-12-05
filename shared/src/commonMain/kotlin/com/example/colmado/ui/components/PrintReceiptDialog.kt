package com.example.colmado.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.Receipt
import com.example.colmado.platform.PrinterDevice
import com.example.colmado.platform.rememberReceiptPrinter
import com.example.colmado.ui.theme.ColmadoColors

private val Muted = Color(0xFF6B7A99)
private val Danger = Color(0xFFD93025)
private val Success = Color(0xFF1FA34A)

/**
 * Imprimir un comprobante: en la impresora Bluetooth de este teléfono (se elige una vez entre
 * las emparejadas) o, si no hay impresora, compartirlo como imagen.
 */
@Composable
fun PrintReceiptDialog(receipt: Receipt, onDismiss: () -> Unit) {
    val printer = rememberReceiptPrinter()
    var selected by remember { mutableStateOf(printer.selected()) }
    var choosing by remember { mutableStateOf<List<PrinterDevice>?>(null) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // texto, ¿error?
    var busy by remember { mutableStateOf(false) }

    fun loadPrinters() {
        status = null
        printer.pairedPrinters { r -> r.fold({ choosing = it }, { status = (it.message ?: "No se pudo ver el Bluetooth") to true }) }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Color.White,
        title = { Text("Comprobante ${receipt.number}", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val list = choosing
                if (list != null) {
                    Text("Elige la impresora", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    if (list.isEmpty()) Text(
                        "No hay dispositivos emparejados. Empareja la impresora en Ajustes de Android → Bluetooth (el PIN suele ser 0000 o 1234) y vuelve aquí.",
                        color = Muted, fontSize = 13.sp,
                    )
                    list.forEach { d ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ColmadoColors.Background)
                                .clickable { printer.select(d); selected = d; choosing = null }.padding(12.dp),
                        ) {
                            Text(d.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                            Text(d.address, color = Muted, fontSize = 12.sp)
                        }
                    }
                    TextButton(onClick = { choosing = null }) { Text("Volver") }
                } else {
                    if (printer.bluetoothAvailable) {
                        val p = selected
                        if (p != null) {
                            Big(if (busy) "Imprimiendo…" else "Imprimir en ${p.name}", ColmadoColors.Orange, enabled = !busy) {
                                busy = true; status = null
                                printer.print(receipt) { r ->
                                    busy = false
                                    status = r.fold({ "Comprobante enviado a la impresora" to false }, { (it.message ?: "No se pudo imprimir") to true })
                                }
                            }
                            Text("Cambiar de impresora", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                modifier = Modifier.clickable(enabled = !busy) { loadPrinters() })
                        } else {
                            Big("Elegir impresora Bluetooth", ColmadoColors.Orange, enabled = true) { loadPrinters() }
                        }
                    }
                    Big("Compartir como imagen", ColmadoColors.Blue, enabled = !busy) { printer.shareImage(receipt) }
                    Text("La imagen se puede enviar por WhatsApp o Telegram, o imprimir desde otro sitio.", color = Muted, fontSize = 12.sp)
                }
                status?.let { (t, err) -> Text(t, color = if (err) Danger else Success, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cerrar") } },
    )
}

@Composable
private fun Big(text: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp))
            .background(if (enabled) color else color.copy(alpha = 0.4f)).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) }
}
