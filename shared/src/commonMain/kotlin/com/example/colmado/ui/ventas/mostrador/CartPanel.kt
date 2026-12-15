package com.example.colmado.ui.ventas.mostrador

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.session.LocalSession
import com.example.colmado.data.SellerPermission
import com.example.colmado.ui.components.CartIcon
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.ClockIcon
import com.example.colmado.ui.components.ProductArt
import com.example.colmado.ui.components.TrashIcon
import com.example.colmado.ui.theme.ColmadoColors

private val Danger = Color(0xFFD93025)
private val Success = Color(0xFF1FA34A)
private val Muted = Color(0xFF6B7A99)

/** Detalle de venta y cobro. En tablet va fijo a la derecha; en móvil, como hoja inferior. */
@Composable
fun CartPanel(vm: MostradorViewModel, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) = BoxWithConstraints(modifier) {
    // La zona de cobro no puede quitarle todo el alto a la lista de productos (p. ej. en el pago mixto):
    // los productos conservan al menos ~2 líneas y el cobro se desplaza si no cabe; el botón Cobrar queda fijo
    val chargeMax = if (constraints.hasBoundedHeight) (maxHeight - 360.dp).coerceAtLeast(120.dp) else null
    Column(Modifier.fillMaxSize()) {
        // Cabecera
        if (onClose != null) {
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.width(44.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Color(0xFFD5DFEF))) }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Detalle de venta", color = ColmadoColors.NavyText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${vm.itemCount} ${if (vm.itemCount == 1) "producto" else "productos"}",
                    color = Muted,
                    fontSize = 13.sp,
                )
            }
            if (vm.cart.isNotEmpty()) {
                if (LocalSession.current?.can(SellerPermission.SUSPEND_SALE) != false)
                    SmallAction("En espera", ColmadoColors.Orange) { vm.suspendSale(); onClose?.invoke() }
                SmallAction("Vaciar", Danger) { vm.clearCart() }
            }
            if (onClose != null) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { Chevron(Modifier.size(22.dp).rotate(90f), color = ColmadoColors.NavyText) }
            }
        }
        HorizontalDivider(color = Color(0xFFE3EAF5))

        // Líneas del carrito
        if (vm.cart.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CartIcon(Modifier.size(64.dp), color = Color(0xFFC3D2EA))
                Text(
                    "Toca un producto del catálogo para agregarlo",
                    color = Muted,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(vm.cart, key = { it.product.id }) { line ->
                    CartLineRow(
                        line,
                        canIncrease = vm.canIncrease(line),
                        onIncrease = { vm.add(line.product) },
                        onDecrease = { vm.decrement(line.product) },
                        onSetQty = { milli -> vm.setQty(line.product, milli) },
                        onRemove = { vm.remove(line.product) },
                    )
                    HorizontalDivider(color = Color(0xFFF0F3F9), modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }

        // Cobro
        ChargeSection(vm, chargeMax)
    }
}

@Composable
private fun SmallAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        color = color,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

@Composable
private fun CartLineRow(
    line: CartLine,
    canIncrease: Boolean,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onSetQty: (Long) -> Long,
    onRemove: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(line.product.color.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { ProductArt(line.product.shape, line.product.color, Modifier.size(36.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                line.product.name,
                color = ColmadoColors.NavyText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("${line.product.priceCents.money()} / ${line.product.unit}", color = Muted, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                QtyButton("−", enabled = true, onClick = onDecrease)
                QtyField(line, onSetQty)
                QtyButton("+", enabled = canIncrease, onClick = onIncrease)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(line.totalCents.money(), color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Box(
                Modifier.padding(top = 6.dp).size(36.dp).clip(CircleShape).clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) { TrashIcon(Modifier.size(20.dp)) }
        }
    }
}

/**
 * Cantidad de la línea, para escribirla directamente (120 unidades, 1,5 lb…). Con − y + cambia de una
 * en una. Si la unidad no admite decimales, solo enteros.
 */
@Composable
private fun QtyField(line: CartLine, onSetQty: (Long) -> Long) {
    var text by remember(line.product.id) { mutableStateOf(line.qtyText) }
    var invalid by remember(line.product.id) { mutableStateOf(false) }
    // Si cambia desde fuera (− / + o el tope de existencias), el campo lo refleja
    LaunchedEffect(line.qtyMilli) {
        if (com.example.colmado.data.Quantities.parse(text, line.product.decimals) != line.qtyMilli) { text = line.qtyText; invalid = false }
    }
    BasicTextField(
        value = text,
        onValueChange = { t ->
            text = t.filter { it.isDigit() || it == ',' || it == '.' }.take(10)
            val milli = com.example.colmado.data.Quantities.parse(text, line.product.decimals)?.takeIf { it > 0 }
            invalid = milli == null
            if (milli != null) onSetQty(milli)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (line.product.decimals) KeyboardType.Decimal else KeyboardType.Number),
        textStyle = TextStyle(color = ColmadoColors.NavyText, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center),
        modifier = Modifier.padding(horizontal = 6.dp).width(72.dp).height(36.dp)
            .clip(RoundedCornerShape(10.dp)).background(Color.White)
            .border(1.5.dp, if (invalid) Danger else Color(0xFFD5DFEF), RoundedCornerShape(10.dp))
            .onFocusChanged { f -> if (!f.isFocused && invalid) { text = line.qtyText; invalid = false } },
        decorationBox = { inner -> Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) { inner() } },
    )
}

@Composable
private fun QtyButton(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (enabled) ColmadoColors.Blue.copy(alpha = 0.12f) else Color(0xFFEEF1F6))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            symbol,
            color = if (enabled) ColmadoColors.Blue else Color(0xFFB0B8C4),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Zona de cobro: descuento, totales, forma de pago, importe recibido y botón Cobrar. */
@Composable
private fun ChargeSection(vm: MostradorViewModel, maxScrollHeight: androidx.compose.ui.unit.Dp? = null) {
    // Licencia vencida: solo lectura, no se puede cobrar
    val readOnly = LocalLicenseAccess.current.readOnly
    val enabled = vm.canCharge && !readOnly
    Column(
        Modifier
            .fillMaxWidth()
            .background(ColmadoColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
    // Todo menos el botón: se desplaza si no cabe
    Column(
        Modifier.fillMaxWidth().then(if (maxScrollHeight != null) Modifier.heightIn(max = maxScrollHeight) else Modifier)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Descuento general: solo para quien tenga el permiso (el administrador siempre)
        if (LocalSession.current?.can(SellerPermission.APPLY_DISCOUNT) != false)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Descuento", color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(76.dp))
            listOf(0, 5, 10, 15).forEach { pct ->
                MiniChip(if (pct == 0) "No" else "$pct %", vm.discountPct == pct, ColmadoColors.Orange) { vm.discountPct = pct }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TotalRow("Subtotal", vm.subtotal.money())
            if (vm.discount > 0) TotalRow("Descuento (${vm.discountPct} %)", "-" + vm.discount.money(), Danger)
            // Recargo por pagar con transferencia: lo paga el cliente y va aparte en el comprobante
            if (vm.surcharge > 0) TotalRow("Recargo por transferencia (${vm.surchargePct} %)", "+" + vm.surcharge.money(), Color(0xFFE08A00))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Text("Total", color = ColmadoColors.NavyText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text(vm.total.money(), color = ColmadoColors.Blue, fontSize = 26.sp, fontWeight = FontWeight.Black)
            }
        }
        // Forma de pago
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val canFiar = LocalSession.current?.can(SellerPermission.SELL_ON_CREDIT) != false
            PaymentMethod.entries.filter { it != PaymentMethod.Fiado || canFiar }.forEach { m ->
                MiniChip(m.label, vm.payment == m, ColmadoColors.Blue) { vm.payment = m }
            }
        }
        if (vm.payment == PaymentMethod.Fiado) CustomerRow(vm)
        if (vm.payment == PaymentMethod.Efectivo || vm.payment == PaymentMethod.Mixto) {
            CashInput(vm)
        }
        if (vm.needsTransferProof) TransferProofInput(vm)
    }
        // Botón principal (siempre a la vista)
        val shape = RoundedCornerShape(18.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(shape)
                .background(if (enabled) ColmadoColors.Orange else Color(0xFFF3C9A3))
                .clickable(enabled = enabled, onClick = vm::charge),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (readOnly) "Solo lectura · licencia vencida" else "Cobrar ${vm.total.money()}", color = Color.White, fontSize = if (readOnly) 16.sp else 20.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun CashInput(vm: MostradorViewModel) {
    val label = if (vm.payment == PaymentMethod.Mixto) "Parte en efectivo" else "Importe recibido"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = vm.receivedText,
            onValueChange = { t -> vm.receivedText = t.filter { it.isDigit() || it == '.' || it == ',' } },
            label = { Text(label) },
            prefix = { Text("$") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedBorderColor = ColmadoColors.Blue,
                unfocusedBorderColor = Color(0xFFD5DFEF),
            ),
            modifier = Modifier.weight(1f),
        )
        if (vm.payment != PaymentMethod.Mixto) Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(110.dp)) {
            val change = vm.change
            Text(if (change != null && change < 0) "Falta" else "Cambio", color = Muted, fontSize = 12.sp)
            Text(
                change?.let { if (it < 0) (-it).money() else it.money() } ?: "—",
                color = if (change != null && change < 0) Danger else Success,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
    // Pago mixto: lo que falta lo paga el cliente por transferencia (con el recargo), bien visible
    if (vm.payment == PaymentMethod.Mixto) TransferDue(vm)
    // Atajos de importe
    if (vm.payment == PaymentMethod.Efectivo && vm.total > 0) {
        val total = vm.total
        // Billetes de CUP (100, 200, 500, 1000, 2000 y 5000 pesos) mayores que el total
        val quick = (listOf(total) + listOf(10_000L, 20_000L, 50_000L, 100_000L, 200_000L, 500_000L).filter { it > total }).distinct().take(4)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            quick.forEach { amount ->
                MiniChip(if (amount == total) "Exacto" else amount.money(), false, Success) {
                    vm.receivedText = "${amount / 100}.${(amount % 100).toString().padStart(2, '0')}"
                }
            }
        }
    }
}

/** Recuadro con lo que el cliente debe transferir en un pago mixto. */
@Composable
private fun TransferDue(vm: MostradorViewModel) {
    if (vm.cashExceeds) {
        Text(
            "El efectivo no puede pasar de ${vm.goods.money()}. Si paga todo en efectivo, elige Efectivo.",
            color = Danger, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Danger.copy(alpha = 0.08f)).padding(10.dp),
        )
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ColmadoColors.Blue.copy(alpha = 0.08f))
            .border(1.5.dp, ColmadoColors.Blue.copy(alpha = 0.35f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("A pagar por transferencia", color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                if (vm.surcharge > 0) "Incluye recargo de ${vm.surcharge.money()} (${vm.surchargePct} %)"
                else if (vm.received == null) "Escribe la parte en efectivo" else "Sin recargo",
                color = Muted, fontSize = 12.sp,
            )
        }
        Text(vm.transferAmount.money(), color = ColmadoColors.Blue, fontSize = 22.sp, fontWeight = FontWeight.Black)
    }
}

/** Comprobante opcional de la transferencia: el código que le llegó al cliente y su teléfono. */
@Composable
private fun TransferProofInput(vm: MostradorViewModel) {
    val colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.White,
        unfocusedContainerColor = Color.White,
        focusedBorderColor = ColmadoColors.Blue,
        unfocusedBorderColor = Color(0xFFD5DFEF),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Datos de la transferencia de ${vm.transferAmount.money()} (opcionales)", color = ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = vm.transferCodeText,
                onValueChange = { t -> vm.transferCodeText = t.filter { it.isLetterOrDigit() || it == '-' }.take(40).uppercase() },
                label = { Text("Código del banco") },
                singleLine = true,
                isError = vm.transferCodeText.isNotEmpty() && !vm.transferCodeOk,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                shape = RoundedCornerShape(14.dp),
                colors = colors,
                modifier = Modifier.weight(1.2f),
            )
            OutlinedTextField(
                value = vm.transferPhoneText,
                onValueChange = { t -> vm.transferPhoneText = t.filter { it.isDigit() || it == '+' || it == ' ' }.take(14) },
                label = { Text("Teléfono") },
                singleLine = true,
                isError = vm.transferPhoneText.isNotEmpty() && !vm.transferPhoneOk,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(14.dp),
                colors = colors,
                modifier = Modifier.weight(1f),
            )
        }
        val hint = when {
            !vm.transferCodeOk -> "El código tiene de 4 a 40 letras, números o guiones"
            !vm.transferPhoneOk -> "El teléfono desde el que transfirió: móvil de 8 cifras (5xxxxxxx)"
            else -> null
        }
        if (hint != null) Text(hint, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun TotalRow(label: String, value: String, color: Color = ColmadoColors.NavyText) {
    Row {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MiniChip(text: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.White else ColmadoColors.NavyText,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else Color.White)
            .border(BorderStroke(1.dp, if (selected) accent else Color(0xFFD5DFEF)), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Lista de ventas aparcadas para recuperarlas. */
@Composable
fun SuspendedSalesDialog(sales: List<SuspendedSale>, onResume: (SuspendedSale) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClockIcon(Modifier.size(22.dp), color = ColmadoColors.Orange)
                Text("Ventas en espera", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 8.dp))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sales.isEmpty()) Text("No hay ventas en espera.", color = Muted)
                sales.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ColmadoColors.Background)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Venta #${s.id}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                            Text("${s.items} productos · ${s.totalCents.money()}", color = Muted, fontSize = 13.sp)
                        }
                        Text(
                            "Recuperar",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(ColmadoColors.Blue)
                                .clickable { onResume(s) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/** Comprobante tras el cobro. */
@Composable
fun SaleCompletedDialog(sale: CompletedSale, onPrint: () -> Unit, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = Color.White,
        title = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(Success),
                    contentAlignment = Alignment.Center,
                ) { Text("✓", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
                Text("Venta registrada", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 10.dp))
                Text("Comprobante N.º ${sale.number}", color = Muted, fontSize = 14.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sale.lines.forEach { l ->
                    Row {
                        Text("${l.product.name} × ${l.qtyText} ${l.product.unit}", color = ColmadoColors.NavyText, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(l.totalCents.money(), color = ColmadoColors.NavyText, fontSize = 14.sp)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color(0xFFE3EAF5))
                if (sale.discountCents > 0) TotalRow("Descuento", "-" + sale.discountCents.money(), Danger)
                if (sale.surchargeCents > 0) TotalRow("Recargo por transferencia", "+" + sale.surchargeCents.money(), Color(0xFFE08A00))
                Row {
                    Text("Total", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Text(sale.totalCents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 18.sp)
                }
                TotalRow("Forma de pago", sale.method.label)
                sale.cashCents?.let { TotalRow("Efectivo recibido", it.money()) }
                sale.changeCents?.let { TotalRow("Cambio", it.money(), Success) }
                sale.customerName?.let { TotalRow("Fiado a", it, Danger) }
                if (sale.method == PaymentMethod.Mixto && sale.cashCents != null) {
                    TotalRow("Transferencia", (sale.totalCents - sale.cashCents).money())
                }
                sale.transferCode?.let { TotalRow("Código de la transferencia", it) }
                sale.transferPhone?.let { TotalRow("Teléfono", it) }
            }
        },
        confirmButton = {
            Text(
                "Nueva venta",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(ColmadoColors.Orange)
                    .clickable(onClick = onDone)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        },
        dismissButton = { TextButton(onClick = onPrint) { Text("Imprimir") } },
    )
}

/** Cliente al que se fía: el elegido y el botón para cambiarlo. */
@Composable
private fun CustomerRow(vm: MostradorViewModel) {
    var picking by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, if (vm.customer == null) Danger else Color(0xFFE3EAF5), RoundedCornerShape(14.dp))
            .clickable { picking = true }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Fiado a", color = Muted, fontSize = 12.sp)
            Text(vm.customer?.second ?: "Elige el cliente", color = if (vm.customer == null) Danger else ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
        }
        Text(if (vm.customer == null) "Elegir" else "Cambiar", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold)
    }
    if (picking) CustomerPickerDialog(vm, onDismiss = { picking = false })
}

@Composable
private fun CustomerPickerDialog(vm: MostradorViewModel, onDismiss: () -> Unit) {
    val customers = remember { vm.customers() }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("¿A quién se le fía?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(60) }, singleLine = true,
                    label = { Text("Buscar o escribir un cliente nuevo") }, modifier = Modifier.fillMaxWidth(),
                )
                val q = query.trim()
                val shown = customers.filter { q.isEmpty() || it.second.contains(q, ignoreCase = true) }
                LazyColumn(Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(shown, key = { it.first }) { (id, name, debt) ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { vm.customer = id to name; onDismiss() }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            if (debt > 0) Text("debe ${debt.money()}", color = Danger, fontSize = 12.sp)
                        }
                    }
                    if (q.isNotEmpty() && customers.none { it.second.equals(q, ignoreCase = true) }) item {
                        Text(
                            "+ Crear cliente «$q»", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { if (vm.addCustomer(q)) onDismiss() }.padding(horizontal = 8.dp, vertical = 12.dp),
                        )
                    }
                    if (shown.isEmpty() && q.isEmpty()) item { Text("Aún no hay clientes. Escribe el nombre para crearlo.", color = Muted, fontSize = 13.sp) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
