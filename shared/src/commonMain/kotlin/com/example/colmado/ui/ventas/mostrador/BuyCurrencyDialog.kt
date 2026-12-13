package com.example.colmado.ui.ventas.mostrador

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.CurrencyPurchaseService
import com.example.colmado.data.Rates
import com.example.colmado.ui.components.AdminIcon
import com.example.colmado.ui.components.AdminIconArt
import com.example.colmado.ui.theme.ColmadoColors

private val Danger = Color(0xFFD93025)
private val Success = Color(0xFF1FA34A)
private val Muted = Color(0xFF6B7A99)

/**
 * Compra de divisas: el cliente entrega USD, EUR…, y se le paga en efectivo de la caja
 * con la tasa vigente. Ese efectivo se resta de la recaudación.
 */
@Composable
fun BuyCurrencyDialog(
    service: CurrencyPurchaseService,
    userId: String,
    locationId: String,
    baseCode: String,
    readOnly: Boolean,
    onDismiss: () -> Unit,
) {
    val buyable = remember { service.buyable() }
    var selected by remember { mutableStateOf(buyable.firstOrNull()?.currency?.code) }
    var amountText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<Long?>(null) } // efectivo pagado al confirmar

    val current = buyable.firstOrNull { it.currency.code == selected }
    val amount = parseMoney(amountText)?.takeIf { it > 0 }
    val payout = if (current != null && amount != null) service.payout(amount, current.rateMicro) else null
    // Efectivo que hay en la caja del área (null: caja cerrada): no se puede pagar más
    val cash = remember(done) { service.cashAvailable(locationId) }
    val notEnough = payout != null && (cash == null || payout > cash)

    if (done != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Color.White,
            title = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(Success), contentAlignment = Alignment.Center) {
                        Text("✓", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Compra registrada", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 10.dp))
                }
            },
            text = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Entrega al cliente", color = Muted, fontSize = 15.sp)
                    Text("${done!!.amount()} $baseCode", color = ColmadoColors.Orange, fontSize = 30.sp, fontWeight = FontWeight.Black)
                    Text(
                        "a cambio de ${amount?.amount() ?: ""} ${current?.currency?.code ?: ""}",
                        color = ColmadoColors.NavyText, fontSize = 15.sp,
                    )
                }
            },
            confirmButton = { PillButton("Listo", ColmadoColors.Orange, onClick = onDismiss) },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AdminIconArt(AdminIcon.Currency, Modifier.size(34.dp))
                Text("Comprar divisa", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 10.dp))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (buyable.isEmpty()) {
                    Text(
                        "No hay divisas con tasa de cambio. El administrador debe añadirlas y fijar su tasa en Administración → Monedas y tasas.",
                        color = ColmadoColors.NavyText, fontSize = 15.sp,
                    )
                    return@Column
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    buyable.forEach { b ->
                        val on = b.currency.code == selected
                        Text(
                            b.currency.code,
                            color = if (on) Color.White else ColmadoColors.NavyText,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) ColmadoColors.Blue else ColmadoColors.Background)
                                .border(1.dp, if (on) ColmadoColors.Blue else Color(0xFFD5DFEF), RoundedCornerShape(50))
                                .clickable { selected = b.currency.code; error = null }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                        )
                    }
                }
                current?.let {
                    Text("Tasa: 1 ${it.currency.code} = ${Rates.format(it.rateMicro)} $baseCode", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(10); error = null },
                    label = { Text("Cantidad que entrega el cliente (${selected ?: ""})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ColmadoColors.Blue, unfocusedBorderColor = Color(0xFFD5DFEF)),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFF3E6)).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Pagar al cliente en efectivo", color = Muted, fontSize = 13.sp)
                    Text(
                        if (payout != null) "${payout.amount()} $baseCode" else "—",
                        color = ColmadoColors.Orange, fontSize = 26.sp, fontWeight = FontWeight.Black,
                    )
                    Text("Sale de la caja y se resta de la recaudación", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
                Text(
                    if (cash == null) "La caja de esta área está cerrada: ábrela para comprar divisas."
                    else "Efectivo en caja: ${cash.coerceAtLeast(0).amount()} $baseCode",
                    color = if (cash == null || notEnough) Danger else Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                )
                if (cash != null && notEnough) Text("No hay efectivo suficiente en la caja para pagar esta compra.", color = Danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (readOnly) Text("Licencia vencida: modo solo lectura.", color = Danger, fontSize = 13.sp)
                error?.let { Text(it, color = Danger, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            if (buyable.isNotEmpty()) PillButton("Confirmar compra", ColmadoColors.Orange, enabled = payout != null && !notEnough && !readOnly) {
                val c = current ?: return@PillButton
                when (val r = service.buy(c.currency.code, amount!!, c.rateMicro, userId, locationId)) {
                    is CurrencyPurchaseService.Result.Done -> done = r.baseCents
                    is CurrencyPurchaseService.Result.Error -> error = r.message
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (buyable.isEmpty()) "Cerrar" else "Cancelar") } },
    )
}

@Composable
private fun PillButton(text: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) color else color.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

/** 9850000 → "98,500.00" (sin símbolo: la moneda se indica con su código). */
private fun Long.amount(): String {
    val units = (this / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return units + "." + (this % 100).toString().padStart(2, '0')
}
