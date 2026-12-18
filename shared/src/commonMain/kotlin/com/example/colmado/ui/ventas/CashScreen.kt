package com.example.colmado.ui.ventas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.PlatformBackHandler
import com.example.colmado.data.CashService
import com.example.colmado.data.CashSummary
import com.example.colmado.data.Quantities
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.rememberShareText
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.almacen.Danger
import com.example.colmado.ui.almacen.Muted
import com.example.colmado.ui.almacen.Success
import com.example.colmado.ui.almacen.Warning
import com.example.colmado.ui.almacen.parseCents
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money
import kotlinx.coroutines.delay

/**
 * Área de Venta → Cierres de caja: cajas abiertas con su arqueo en vivo, abrir caja, cerrar
 * contando el efectivo e historial de cierres. La caja es del área: suma lo que vendió
 * cualquiera en ella (también el administrador desde su móvil, al sincronizar).
 */
@Composable
fun CashScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val cash = remember { CashService(db, deviceCode) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val areas = remember {
        db.locationsQueries.selectByKind("SALES_AREA").executeAsList()
            .filter { session.isAdmin || it.id == session.location?.id }
    }
    // IPV de cualquier turno, en Excel o PDF (desde la lista y desde el detalle)
    val exportIpv = rememberIpvExporter(remember { com.example.colmado.data.IpvService(db, deviceCode) })
    val goods = remember { com.example.colmado.data.ShiftGoodsService(db, deviceCode) }
    val staff = remember { com.example.colmado.data.StaffService(db, deviceCode) }
    // Lo vendido en otros móviles llega por la sincronización: se refresca solo
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    LaunchedEffect(dataVersion) { version++ } // llegan cambios de otros equipos

    selected?.let { id ->
        PlatformBackHandler { selected = null; version++ }
        CashDetail(id, cash, exportIpv, { sid -> goods.of(sid)?.exits.orEmpty() }, staff, session, version, db, deviceCode, onBack = { selected = null; version++ }) { msg -> notice = msg to false; selected = null; version++ }
        return
    }

    val sessions = remember(version) { cash.sessions().filter { s -> areas.any { it.id == s.location_id } } }
    val readOnly = LocalLicenseAccess.current.readOnly
    VentasScaffold("Cierres de caja", onBack) {
        notice?.let { Notice(it.first, it.second) }
        if (areas.isEmpty()) Text("No tienes un área de venta asignada.", color = Muted)
        areas.forEach { area ->
            val open = sessions.firstOrNull { it.location_id == area.id && it.closed_at == null }
            if (open != null) {
                val s = remember(open.id, version) { cash.summary(open.id) } ?: return@forEach
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).clickable { notice = null; selected = open.id }.padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(area.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Text("Abierta ${formatDateTime(open.opened_at)} por ${s.openedBy}", color = Muted, fontSize = 12.sp)
                        }
                        Text("Abierta", color = Success, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Success.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 3.dp))
                    }
                    Row(Modifier.padding(top = 10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Vendido", color = Muted, fontSize = 12.sp)
                            Text(s.salesCents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Efectivo en caja", color = Muted, fontSize = 12.sp)
                            Text(s.expectedCents.money(), color = ColmadoColors.Blue, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        }
                    }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Tocar para ver el arqueo y cerrar ›", color = ColmadoColors.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IpvButtons { pdf -> exportIpv(open.id, pdf) }
                    }
                }
            } else AdminCard {
                var fondo by remember(area.id) { mutableStateOf("") }
                SectionTitle(area.name, "Caja cerrada. Ábrela con el efectivo que hay al empezar.")
                Field("Fondo inicial", fondo, { fondo = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10) }, keyboard = KeyboardType.Decimal)
                ActionButton("Abrir caja", Modifier.fillMaxWidth(), enabled = !readOnly) {
                    val cents = if (fondo.isBlank()) 0L else parseCents(fondo)
                    if (cents == null) notice = "El fondo no es un importe válido" to true
                    else cash.open(area.id, cents, session.user.id).fold(
                        { notice = "Caja de ${area.name} abierta con ${cents.money()}" to false; version++ },
                        { notice = (it.message ?: "No se pudo abrir") to true; version++ },
                    )
                }
            }
        }
        val closed = sessions.filter { it.closed_at != null }
        if (closed.isNotEmpty()) {
            SectionTitle("Cierres anteriores")
            closed.forEach { c ->
                val diff = (c.counted_cents ?: 0) - (c.expected_cents ?: 0)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { notice = null; selected = c.id }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(formatDateTime(c.closed_at!!), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                        Text(areas.firstOrNull { it.id == c.location_id }?.name ?: "", color = Muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text((c.counted_cents ?: 0).money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                        Text(diffLabel(diff), color = diffColor(diff), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        IpvButtons(Modifier.padding(top = 6.dp)) { pdf -> exportIpv(c.id, pdf) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CashDetail(id: String, cash: CashService, exportIpv: (String, Boolean) -> Unit, exitsOf: (String) -> List<com.example.colmado.data.GoodsReception>, staff: com.example.colmado.data.StaffService, session: Session, tick: Int, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit, onClosed: (String) -> Unit) {
    // Pestañas: el arqueo y cierre, y aparte los productos vendidos en el turno
    var productsTab by rememberSaveable(id) { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    val s = remember(version, tick) { cash.summary(id) } ?: return
    var counted by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Long?>(null) }
    // Responsabilidad material: el faltante del cierre se carga a quien trabajó en el turno
    var responsibility by remember { mutableStateOf<Long?>(null) }
    val share = rememberShareText("Enviar cierre de caja")
    val readOnly = LocalLicenseAccess.current.readOnly

    VentasScaffold("Caja · ${s.location}", onBack) {
        AdminCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (s.open) "Caja abierta" else "Caja cerrada", color = if (s.open) Success else Muted, fontWeight = FontWeight.Bold)
                    Text("Abrió ${s.openedBy} · ${formatDateTime(s.session.opened_at)}", color = Muted, fontSize = 12.sp)
                    s.session.closed_at?.let { Text("Cerró ${s.closedBy ?: "—"} · ${formatDateTime(it)}", color = Muted, fontSize = 12.sp) }
                }
                TextLink("Compartir") { share(cashText(s)) }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(4.dp)) {
            Tab("Arqueo", !productsTab, Modifier.weight(1f)) { productsTab = false }
            Tab("Productos vendidos", productsTab, Modifier.weight(1f)) { productsTab = true }
        }
        if (productsTab) {
            val shiftSales = remember(id, version, tick) {
                val sh = s.session
                com.example.colmado.data.SalesService(db, deviceCode).sales(sh.opened_at, (sh.closed_at ?: com.example.colmado.data.nowMillis()) + 1, sh.location_id)
                    .filter { it.doc.cash_session_id == sh.id }
            }
            ShiftSoldProductsTab(s.session, shiftSales, db, deviceCode)
            return@VentasScaffold
        }
        // IPV del turno (Inicial · Entradas · Total · Ventas · Final · Importe) en Excel o PDF
        AdminCard {
            SectionTitle("IPV del turno", "Inicial · Entradas · Total · Ventas · Final · Importe de cada producto del área")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton("Exportar Excel", Modifier.weight(1f), color = Success) { exportIpv(id, false) }
                ActionButton("Exportar PDF", Modifier.weight(1f), color = Danger) { exportIpv(id, true) }
            }
        }
        AdminCard {
            SectionTitle("Efectivo (${s.salesCount} ${if (s.salesCount == 1) "venta" else "ventas"})")
            LinesTable(buildList {
                add(Triple("Fondo inicial", s.session.opening_cents.money(), ColmadoColors.NavyText))
                add(Triple("+ Ventas en efectivo", s.cashSalesCents.money(), ColmadoColors.NavyText))
                if (s.cashAbonosCents > 0) add(Triple("+ Abonos de fiado", s.cashAbonosCents.money(), ColmadoColors.NavyText))
                if (s.refundsCents > 0) add(Triple("− Devoluciones (${s.returnsCount})", "-" + s.refundsCents.money(), Danger))
                if (s.currencyPaidCents > 0) add(Triple("− Compra de divisas", "-" + s.currencyPaidCents.money(), Danger))
                if (s.advancesCents > 0) add(Triple("− Anticipos al personal", "-" + s.advancesCents.money(), Danger))
            })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Debe haber", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Text((s.session.expected_cents ?: s.expectedCents).money(), color = ColmadoColors.Blue, fontWeight = FontWeight.Black, fontSize = 22.sp)
            }
            if (!s.open) {
                val diff = s.differenceCents ?: 0
                LinesTable(listOf(
                    Triple("Contado", (s.session.counted_cents ?: 0).money(), ColmadoColors.NavyText),
                    Triple(if (diff < 0) "Faltante" else if (diff > 0) "Sobrante" else "Diferencia", diffLabel(diff), diffColor(diff)),
                ))
                s.session.notes?.let { Text("Nota: $it", color = Muted, fontSize = 13.sp) }
                if (s.changedAfterClose) Notice(
                    "Después del cierre llegaron movimientos de otro móvil: ahora debería haber ${s.expectedCents.money()}.", true,
                )
            }
        }
        if (s.foreign.isNotEmpty()) AdminCard {
            SectionTitle("Otras monedas en la caja")
            CashTable(s.foreign) { f ->
                Column(Modifier.weight(1f)) {
                    Text(f.code, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Cobrado en ventas ${f.fromSalesCents.plain()} · comprado ${f.boughtCents.plain()}", color = Muted, fontSize = 12.sp)
                }
                Text("${f.totalCents.plain()} ${f.code}", color = ColmadoColors.NavyText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        AdminCard {
            SectionTitle("Otros cobros (no son efectivo)")
            LinesTable(buildList {
                add(Triple(if (s.surchargeCents > 0) "Transferencias (incluye ${s.surchargeCents.money()} de recargo)" else "Transferencias", s.transferCents.money(), ColmadoColors.NavyText))
                add(Triple("Tarjeta", s.cardCents.money(), ColmadoColors.NavyText))
                if (s.foreignSalesBaseCents > 0) add(Triple("En otras monedas (al cambio)", s.foreignSalesBaseCents.money(), ColmadoColors.NavyText))
                add(Triple("Fiado", s.creditCents.money(), if (s.creditCents > 0) Danger else ColmadoColors.NavyText))
                if (s.otherAbonosCents > 0) add(Triple("Abonos por transferencia/tarjeta", s.otherAbonosCents.money(), ColmadoColors.NavyText))
            })
            Line("Total vendido", s.salesCents.money())
        }
        // Cada transferencia con su código y teléfono, para cuadrarlas con la cuenta del banco
        if (s.transfers.isNotEmpty()) AdminCard {
            SectionTitle("Transferencias del turno (${s.transfers.size})", "Compáralas con los avisos del banco: código, teléfono e importe.")
            CashTable(s.transfers) { t ->
                    Column(Modifier.weight(1f)) {
                        Text(t.code ?: "Sin código", color = if (t.code == null) Warning else ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${formatDateTime(t.at).substringAfter(' ')} · ${t.phone ?: "sin teléfono"} · ${t.label}",
                            color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(t.amountCents.money(), color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Line("Total por transferencia", s.transfersTotalCents.money())
        }
        if (s.sellers.isNotEmpty()) AdminCard {
            SectionTitle("Quién vendió")
            LinesTable(s.sellers.map { v -> Triple("${v.name} (${v.sales} ${if (v.sales == 1) "venta" else "ventas"})", v.totalCents.money(), ColmadoColors.NavyText) })
        }
        // Mermas, consumo, ajustes y envíos a otra ubicación hechos en el área durante el turno (no son ventas)
        val exits = remember(version, tick) { exitsOf(id) }
        if (exits.isNotEmpty()) AdminCard {
            SectionTitle("Salidas de mercancía del turno (${exits.size})", "Lo que salió de ${s.location} sin venderse: mermas, consumo, ajustes, envíos…")
            CashTable(exits.flatMap { r -> r.lines.map { l -> r to l } }) { (r, l) ->
                Column(Modifier.weight(1f)) {
                    Text(l.name, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${r.kind} · ${r.number}" + (r.from.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") + " · ${formatDateTime(r.at).substringAfter(' ')}",
                        color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("−${Quantities.format(l.qtyMilli)} ${l.unit}", color = Danger, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        // Lo que quedó en el mostrador: al cerrar se guarda tal como estaba ese día
        if (s.remaining.isNotEmpty()) AdminCard {
            val left = s.remaining.filter { it.qtyMilli > 0 }
            val soldOut = s.remaining.filter { it.qtyMilli <= 0 }
            SectionTitle(
                if (s.open) "Lo que hay en el mostrador" else "Lo que quedó en el mostrador",
                if (s.open) "Existencias de ahora en ${s.location}" else "Existencias de ${s.location} al cerrar la caja",
            )
            CashTable(left) { r ->
                Text(r.name, color = ColmadoColors.NavyText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${Quantities.format(r.qtyMilli)} ${r.unit}", color = ColmadoColors.NavyText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            if (soldOut.isNotEmpty()) {
                Text("Agotados (${soldOut.size})", color = Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                Text(soldOut.joinToString(" · ") { it.name }, color = Danger, fontSize = 13.sp)
            }
            Line("${left.size} productos · valor a precio de venta", s.remainingValueCents.money())
        }
        if (s.open && !readOnly) AdminCard {
            SectionTitle("Cerrar caja", "Cuenta el efectivo (moneda nacional) que hay en la caja.")
            Field("Efectivo contado", counted, { counted = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10); error = null }, keyboard = KeyboardType.Decimal)
            parseCents(counted)?.let { c ->
                val diff = c - s.expectedCents
                Text(if (diff == 0L) "Cuadra" else diffLabel(diff), color = diffColor(diff), fontWeight = FontWeight.Bold)
            }
            Field("Nota (opcional)", notes, { notes = it.take(120) })
            Text(
                "Si se vendió desde otro móvil (por ejemplo, el administrador), sincroniza antes de cerrar para que esas ventas cuenten.",
                color = Muted, fontSize = 12.sp,
            )
            Notice(error, true)
            ActionButton("Cerrar caja", Modifier.fillMaxWidth(), color = ColmadoColors.Blue, enabled = counted.isNotBlank()) {
                val c = parseCents(counted)
                if (c == null) error = "Indica el efectivo contado" else confirm = c
            }
            // Con faltante: se puede cargar a quien trabajó en el turno (se le descuenta del salario) y cerrar
            // (solo con el módulo Personal y nómina en la licencia)
            if (LocalLicenseAccess.current.license?.modules?.contains(com.example.colmado.licensing.LicenseModule.Personal) == true)
            parseCents(counted)?.takeIf { it < s.expectedCents }?.let { c ->
                ActionButton("Aplicar responsabilidad material", Modifier.fillMaxWidth(), color = Danger) { error = null; responsibility = c }
                Text("Carga el faltante de ${(s.expectedCents - c).money()} a quien trabajó en el turno: se le descontará del salario en la nómina.", color = Muted, fontSize = 12.sp)
            }
        }
        // Faltantes ya cargados al personal en este turno
        val charges = remember(version, tick) { staff.chargesOfSession(id) }
        if (charges.isNotEmpty()) AdminCard {
            SectionTitle("Responsabilidad material aplicada", "Se descuenta del salario en la nómina")
            CashTable(charges) { ch ->
                Column(Modifier.weight(1f)) {
                    Text(staff.userName(ch.user_id), color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(when (ch.status) { "PENDING" -> "Pendiente de descontar"; "DEDUCTED" -> "Descontado en nómina"; else -> "Perdonado" }, color = Muted, fontSize = 12.sp)
                }
                Text(ch.amount_cents.money(), color = Danger, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    responsibility?.let { c ->
        val shortage = s.expectedCents - c
        val workers = remember(id) { staff.sessionWorkers(id).ifEmpty { staff.members().filter { it.profile?.active == 1L }.map { it.user } } }
        var chosen by remember(id) { mutableStateOf(workers.map { it.id }.toSet()) }
        val split = staff.splitEqually(shortage, workers.map { it.id }.filter { it in chosen })
        AlertDialog(
            onDismissRequest = { responsibility = null },
            containerColor = Color.White,
            title = { Text("Aplicar responsabilidad material", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Faltante de ${shortage.money()} (contado ${c.money()} · debe haber ${s.expectedCents.money()}). Elige a quién se le carga; se reparte a partes iguales y se le descontará del salario.", color = ColmadoColors.NavyText, fontSize = 14.sp)
                    if (workers.isEmpty()) Text("No hay personal para cargarle el faltante. Crea las fichas en Administración › Personal y nómina.", color = Danger, fontSize = 13.sp)
                    workers.forEach { w ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { chosen = if (w.id in chosen) chosen - w.id else chosen + w.id },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(w.id in chosen, onCheckedChange = null)
                            Text(staff.userName(w.id), color = ColmadoColors.NavyText, modifier = Modifier.weight(1f))
                            split[w.id]?.let { Text(it.money(), color = Danger, fontWeight = FontWeight.Bold) }
                        }
                    }
                    Text("Después se cierra la caja.", color = Muted, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = split.isNotEmpty(), onClick = {
                    responsibility = null
                    cash.close(id, c, notes, session.user.id).fold(
                        {
                            val e = staff.applyCashShortage(id, shortage, split, session.user.id)
                            onClosed("Caja de ${s.location} cerrada: " + (e ?: "faltante de ${shortage.money()} cargado al personal"))
                        },
                        { error = it.message; version++ },
                    )
                }) { Text("Aplicar y cerrar", fontWeight = FontWeight.Bold, color = Danger) }
            },
            dismissButton = { TextButton(onClick = { responsibility = null }) { Text("Volver") } },
        )
    }
    confirm?.let { c ->
        val diff = c - s.expectedCents
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = Color.White,
            title = { Text("¿Cerrar la caja?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Contado ${c.money()} · debe haber ${s.expectedCents.money()}.\n" +
                        (if (diff == 0L) "La caja cuadra." else diffLabel(diff) + ".") +
                        "\nDespués no se podrá vender hasta abrir otra caja.",
                    color = ColmadoColors.NavyText,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    cash.close(id, c, notes, session.user.id).fold(
                        { onClosed("Caja de ${s.location} cerrada" + if (diff == 0L) ": cuadra" else ": ${diffLabel(diff).lowercase()}") },
                        { error = it.message; version++ },
                    )
                }) { Text("Cerrar caja", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Volver") } },
        )
    }
}

/** Exporta el IPV de un turno: (id de la caja, true = PDF / false = Excel). */
@Composable
private fun rememberIpvExporter(service: com.example.colmado.data.IpvService): (String, Boolean) -> Unit {
    val exportFile = com.example.colmado.platform.rememberFileExporter()
    val business = LocalLicenseAccess.current.license?.business
    return { sessionId, pdf ->
        service.of(sessionId, business)?.let { report ->
            // Fecha del turno en el nombre: IPV_Area_de_venta_1_2026-12-08
            val date = formatDateTime(report.openedAt).substringBefore(' ').split('/').reversed().joinToString("-")
            val name = com.example.colmado.data.export.IpvExport.baseName(report, date)
            exportFile(
                if (pdf) com.example.colmado.data.export.IpvExport.pdf(report, ::formatDateTime, name)
                else com.example.colmado.data.export.IpvExport.xlsx(report, ::formatDateTime, name)
            )
        }
    }
}

/** «IPV · Excel · PDF»: botones pequeños para exportar sin entrar en el detalle de la caja. */
@Composable
private fun IpvButtons(modifier: Modifier = Modifier, onExport: (pdf: Boolean) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("IPV", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        listOf(false to ("Excel" to Success), true to ("PDF" to Danger)).forEach { (pdf, look) ->
            Text(
                look.first, color = look.second, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(look.second.copy(alpha = 0.12f))
                    .clickable { onExport(pdf) }.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

private val TableLine = Color(0xFFD5DFEF)
private val TableStripe = Color(0xFFF4F7FC)

/** Listado como tabla: borde, una línea entre filas y filas alternas sombreadas, para no confundir las filas. */
@Composable
private fun <T> CashTable(items: List<T>, row: @Composable androidx.compose.foundation.layout.RowScope.(T) -> Unit) {
    if (items.isEmpty()) return
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, TableLine, shape)) {
        items.forEachIndexed { i, item ->
            if (i > 0) HorizontalDivider(color = TableLine)
            Row(
                Modifier.fillMaxWidth().background(if (i % 2 == 1) TableStripe else Color.White).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { row(item) }
        }
    }
}

/** Tabla de concepto e importe (con su color). */
@Composable
private fun LinesTable(rows: List<Triple<String, String, Color>>) = CashTable(rows) { (label, value, color) ->
    Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
    Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Line(label: String, value: String, color: Color = ColmadoColors.NavyText) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun diffLabel(diff: Long) = when {
    diff == 0L -> "Cuadra"
    diff < 0 -> "Faltan ${(-diff).money()}"
    else -> "Sobran ${diff.money()}"
}

private fun diffColor(diff: Long) = when {
    diff == 0L -> Success
    diff < 0 -> Danger
    else -> Warning
}

private fun Long.plain(): String = "${this / 100}.${(this % 100).toString().padStart(2, '0')}"

private fun cashText(s: CashSummary): String = buildString {
    appendLine("Cierre de caja · ${s.location}")
    appendLine("Abrió ${s.openedBy}: ${formatDateTime(s.session.opened_at)}")
    s.session.closed_at?.let { appendLine("Cerró ${s.closedBy ?: "—"}: ${formatDateTime(it)}") }
    appendLine()
    appendLine("Ventas: ${s.salesCount} · ${s.salesCents.money()}")
    appendLine("Fondo inicial: ${s.session.opening_cents.money()}")
    appendLine("Ventas en efectivo: ${s.cashSalesCents.money()}")
    if (s.cashAbonosCents > 0) appendLine("Abonos de fiado: ${s.cashAbonosCents.money()}")
    if (s.refundsCents > 0) appendLine("Devoluciones: -${s.refundsCents.money()}")
    if (s.currencyPaidCents > 0) appendLine("Compra de divisas: -${s.currencyPaidCents.money()}")
    appendLine("Debe haber: ${(s.session.expected_cents ?: s.expectedCents).money()}")
    s.session.counted_cents?.let { appendLine("Contado: ${it.money()} (${diffLabel(s.differenceCents ?: 0)})") }
    appendLine()
    appendLine("Transferencias: ${s.transferCents.money()}")
    appendLine("Tarjeta: ${s.cardCents.money()}")
    appendLine("Fiado: ${s.creditCents.money()}")
    s.foreign.forEach { appendLine("${it.code} en caja: ${it.totalCents.plain()}") }
    if (s.transfers.isNotEmpty()) {
        appendLine()
        appendLine("Transferencias del turno (${s.transfers.size}):")
        s.transfers.forEach { t ->
            appendLine("${formatDateTime(t.at).substringAfter(' ')}  ${t.code ?: "sin código"}  ${t.phone ?: "sin teléfono"}  ${t.amountCents.money()}  (${t.label})")
        }
        appendLine("Total por transferencia: ${s.transfersTotalCents.money()}")
    }
    val left = s.remaining.filter { it.qtyMilli > 0 }
    if (s.remaining.isNotEmpty()) {
        appendLine()
        appendLine(if (s.open) "En el mostrador ahora:" else "Quedó en el mostrador:")
        left.forEach { appendLine("${it.name}: ${Quantities.format(it.qtyMilli)} ${it.unit}") }
        s.remaining.filter { it.qtyMilli <= 0 }.takeIf { it.isNotEmpty() }?.let { appendLine("Agotados: " + it.joinToString(", ") { r -> r.name }) }
    }
}
