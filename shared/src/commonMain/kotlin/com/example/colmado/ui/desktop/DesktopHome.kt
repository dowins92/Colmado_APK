package com.example.colmado.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.AlertsService
import com.example.colmado.data.CashService
import com.example.colmado.data.CustomerService
import com.example.colmado.data.DocumentType
import com.example.colmado.data.OperationsService
import com.example.colmado.data.Quantities
import com.example.colmado.data.SalesService
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.todayIso
import com.example.colmado.session.Session
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money
import kotlinx.coroutines.delay

private val Green = Color(0xFF1FA34A)
private val Red = Color(0xFFD93025)
private val Grey = Color(0xFF6B7A99)

/** A dónde puede ir el usuario desde el Inicio (null = no tiene acceso). */
class DesktopHomeActions(
    val mostrador: () -> Unit,
    val sales: () -> Unit,
    val cash: () -> Unit,
    val customers: () -> Unit,
    val reports: () -> Unit,
    val entries: (() -> Unit)? = null,
    val transfers: (() -> Unit)? = null,
    val alerts: (() -> Unit)? = null,
    val activity: (() -> Unit)? = null,
)

/** Un aviso del negocio (alertas de almacén, caja cerrada…), para el Inicio y la campana. */
data class BusinessAlert(val icon: DIcon, val color: Color, val title: String, val detail: String, val toAlerts: Boolean, val toRequests: Boolean = false)

/** Avisos del negocio para el usuario (las alertas de almacén, solo para el administrador). */
fun businessAlerts(db: ColmadoDatabase, deviceCode: String, session: Session): List<BusinessAlert> = buildList {
    val requests = com.example.colmado.data.SupplyRequestService(db, deviceCode)
    // Elaborador: sus pedidos que esperan al almacén (no tiene caja)
    if (session.isProducer) {
        requests.pending().filter { it.location_id == session.location?.id }.forEach { r ->
            add(BusinessAlert(DIcon.Cart, ColmadoColors.Orange, "Pedido ${requests.number(r)} pendiente", "Enviado el ${formatDateTime(r.created_at)}", toAlerts = false, toRequests = true))
        }
        return@buildList
    }
    session.location?.let { area ->
        if (CashService(db, deviceCode).openAt(area.id) == null) {
            add(BusinessAlert(DIcon.Wallet, Grey, "Caja cerrada en ${area.name}", "Ábrela para poder vender", toAlerts = false))
        }
    }
    if (!session.isAdmin) return@buildList
    val alerts = AlertsService(db, deviceCode)
    alerts.stock().forEach { s ->
        add(
            BusinessAlert(
                DIcon.Alert, if (s.soldOut) Red else ColmadoColors.Orange,
                (if (s.soldOut) "Agotado: " else "Stock mínimo: ") + s.name,
                "${s.location} · quedan ${Quantities.format(s.qtyMilli)} ${s.unit} (mín. ${Quantities.format(s.minMilli)})",
                toAlerts = true,
            )
        )
    }
    alerts.lowMargins().forEach { m ->
        add(BusinessAlert(DIcon.TrendUp, ColmadoColors.Orange, "Margen bajo: ${m.name}", "Costo ${m.costCents.money()} · precio ${m.priceCents.money()} · sugerido ${m.suggestedCents.money()}", toAlerts = true))
    }
    runCatching { alerts.expiringLots(todayIso(), 30) }.getOrDefault(emptyList()).forEach { e ->
        add(
            BusinessAlert(
                DIcon.Clock, if (e.expired) Red else ColmadoColors.Orange,
                (if (e.expired) "Vencido: " else "Vence pronto: ") + e.name,
                if (e.expired) "Venció el ${e.expiresOn}" else "Vence en ${e.daysLeft} días (${e.expiresOn})",
                toAlerts = true,
            )
        )
    }
    alerts.pendingTransfers().forEach { t ->
        add(BusinessAlert(DIcon.Transfer, ColmadoColors.Blue, "Transferencia por recibir", "Desde el ${formatDateTime(t.created_at)}", toAlerts = true))
    }
    // Pedidos de materias primas de las áreas de elaboración
    if (runCatching { requests.pending() }.getOrDefault(emptyList()).isNotEmpty()) {
        val names = db.locationsQueries.selectActive().executeAsList().associate { it.id to it.name }
        requests.pending().forEach { r ->
            add(BusinessAlert(DIcon.Cart, ColmadoColors.Orange, "Pedido de ${names[r.location_id] ?: "elaboración"}", "${requests.number(r)} · ${formatDateTime(r.created_at)}", toAlerts = false, toRequests = true))
        }
    }
    alerts.pendingOrders().forEach { o ->
        add(BusinessAlert(DIcon.FileText, ColmadoColors.Blue, "Orden de compra pendiente", "Creada el ${formatDateTime(o.created_at)}", toAlerts = true))
    }
}

/** Inicio del PC: centro de operaciones con el resumen del día, accesos rápidos, actividad y alertas. */
@Composable
fun DesktopHome(session: Session, db: ColmadoDatabase, deviceCode: String, actions: DesktopHomeActions) {
    var tick by remember { mutableIntStateOf(0) }
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    LaunchedEffect(dataVersion) { tick++ } // llegan ventas de los móviles
    LaunchedEffect(Unit) { while (true) { delay(60_000); tick++ } } // «hace N min» se mantiene al día
    val areaId = if (session.isAdmin) null else session.location?.id
    val today = remember(tick) {
        val sales = SalesService(db, deviceCode)
        sales.summary(sales.sales(localDayStart(nowMillis()), localDayStart(nowMillis(), 1), areaId))
    }
    val cash = remember(tick) { CashService(db, deviceCode).openSessions().filter { areaId == null || it.location_id == areaId } }
    val debt = remember(tick) { CustomerService(db, deviceCode).totalDebtCents() }
    val alerts = remember(tick) { businessAlerts(db, deviceCode, session).filter { it.toAlerts } }
    val activity = remember(tick) { recentActivity(db, deviceCode, session) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Column {
            Text("Hola, ${session.firstName}", color = ColmadoColors.NavyText, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                if (session.isAdmin) "Resumen general de tu negocio" else "Resumen de ${session.location?.name ?: "tu área"}",
                color = SoftText, fontSize = 14.sp,
            )
        }
        // ---------------------------------------------------------------- Indicadores
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Kpi(DIcon.TrendUp, ColmadoColors.Blue, "Ventas de hoy", today.totalCents.money(),
                "${today.count} ${if (today.count == 1) "venta registrada" else "ventas registradas"}", Modifier.weight(1f), actions.sales)
            Kpi(DIcon.Wallet, if (cash.isEmpty()) Grey else Green, "Estado de caja", if (cash.isEmpty()) "Cerrada" else "Abierta",
                if (cash.isEmpty()) "Ábrela en el Mostrador" else "${cash.size} ${if (cash.size == 1) "caja activa" else "cajas activas"}",
                Modifier.weight(1f), actions.cash)
            Kpi(DIcon.Notebook, Red, "Fiado pendiente", debt.money(), "Clientes por cobrar", Modifier.weight(1f), actions.customers)
            if (actions.alerts != null) Kpi(DIcon.Alert, ColmadoColors.Orange, "Alertas de almacén", alerts.size.toString(),
                if (alerts.isEmpty()) "Todo en orden" else "Requieren atención", Modifier.weight(1f), actions.alerts)
        }
        // ---------------------------------------------------------------- Accesos rápidos
        Card {
            CardHeader("Accesos rápidos", null)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 14.dp)) {
                // El Mostrador sigue siendo la acción principal
                Row(
                    Modifier.weight(1.4f).height(86.dp).clip(RoundedCornerShape(16.dp)).background(ColmadoColors.Orange)
                        .clickable(onClick = actions.mostrador).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        DesktopIcon(DIcon.Cart, Color.White, Modifier.size(26.dp))
                    }
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Abrir Mostrador", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Comenzar a vender", color = Color.White.copy(alpha = 0.88f), fontSize = 13.sp)
                    }
                }
                if (actions.entries != null) QuickAction(DIcon.BoxIn, Green, "Registrar entrada", "Recibir mercancía", Modifier.weight(1f), actions.entries)
                else QuickAction(DIcon.Receipt, ColmadoColors.Blue, "Ventas realizadas", "Consultar el historial", Modifier.weight(1f), actions.sales)
                if (actions.transfers != null) QuickAction(DIcon.Transfer, ColmadoColors.Blue, "Transferencias", "Mover productos", Modifier.weight(1f), actions.transfers)
                else QuickAction(DIcon.Wallet, Green, "Caja", "Arqueo y cierre", Modifier.weight(1f), actions.cash)
                QuickAction(DIcon.BarChart, Color(0xFF7A4FD6), "Ver reportes", "Consultar resultados", Modifier.weight(1f), actions.reports)
            }
        }
        // ---------------------------------------------------------------- Actividad y alertas
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(Modifier.weight(1.25f)) {
                CardHeader("Actividad reciente", "Ventas, entradas y movimientos")
                if (activity.isEmpty()) Empty("Aún no hay operaciones registradas.")
                activity.forEachIndexed { i, a ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Border))
                    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(a.icon, a.color, 36.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(a.title, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${a.where} · ${ago(a.at)}", color = SoftText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        a.amount?.let { Text(it, color = a.amountColor, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                actions.activity?.let { Link("Ver toda la actividad →", it) }
            }
            if (actions.alerts != null) Card(Modifier.weight(1f)) {
                CardHeader("Alertas", if (alerts.isEmpty()) "Nada pendiente" else "${alerts.size} ${if (alerts.size == 1) "pendiente" else "pendientes"}")
                if (alerts.isEmpty()) Empty("Todo en orden en el almacén.")
                alerts.take(6).forEachIndexed { i, a ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Border))
                    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(a.icon, a.color, 36.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(a.title, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a.detail, color = SoftText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (alerts.isNotEmpty()) Link("Ver todas las alertas →", actions.alerts)
            }
        }
    }
}

/** Una operación reciente para el Inicio. */
private data class Activity(val icon: DIcon, val color: Color, val title: String, val where: String, val at: Long, val amount: String?, val amountColor: Color)

private fun recentActivity(db: ColmadoDatabase, deviceCode: String, session: Session): List<Activity> {
    val ops = OperationsService(db, deviceCode)
    val types = if (session.isAdmin) DocumentType.entries.map { it.name } else listOf(DocumentType.SALE.name, DocumentType.SALE_RETURN.name)
    val areaId = if (session.isAdmin) null else session.location?.id
    return db.documentsQueries.documentsOfTypes(types, 40).executeAsList()
        .filter { areaId == null || it.location_from_id == areaId || it.location_to_id == areaId }
        .filter { it.status != "CANCELLED" }
        .take(7)
        .map { d ->
            val type = DocumentType.entries.firstOrNull { it.name == d.type }
            val where = ops.locationName(d.location_from_id ?: d.location_to_id)
            when (type) {
                DocumentType.SALE -> Activity(DIcon.Cart, Green, "Venta registrada", where, d.created_at, "+" + d.total_cents.money(), Green)
                DocumentType.SALE_RETURN -> Activity(DIcon.Undo, Red, "Devolución de venta", where, d.created_at, "-" + d.total_cents.money(), Red)
                DocumentType.RECEIPT, DocumentType.PURCHASE -> Activity(DIcon.BoxIn, ColmadoColors.Blue, "Entrada de mercancía", ops.locationName(d.location_to_id), d.created_at, null, Grey)
                DocumentType.TRANSFER -> Activity(
                    DIcon.Transfer, ColmadoColors.Blue, if (d.status == "DRAFT") "Transferencia por recibir" else "Transferencia",
                    "${ops.locationName(d.location_from_id)} → ${ops.locationName(d.location_to_id)}", d.created_at, null, Grey,
                )
                DocumentType.SHRINKAGE -> Activity(DIcon.Trash, Red, "Merma registrada", where, d.created_at, null, Grey)
                DocumentType.ADJUSTMENT -> Activity(DIcon.ClipboardCheck, ColmadoColors.Orange, "Ajuste de inventario", where, d.created_at, null, Grey)
                DocumentType.PHYSICAL_COUNT -> Activity(DIcon.ClipboardCheck, ColmadoColors.Orange, "Conteo físico", where, d.created_at, null, Grey)
                else -> Activity(DIcon.BoxOut, ColmadoColors.Orange, "Salida de mercancía", where, d.created_at, null, Grey)
            }
        }
}

/** «Hace 5 min», «Hace 2 h», o la fecha. */
private fun ago(at: Long): String {
    val min = (nowMillis() - at) / 60_000
    return when {
        min < 1 -> "Ahora mismo"
        min < 60 -> "Hace $min min"
        min < 24 * 60 -> "Hace ${min / 60} h"
        else -> formatDateTime(at)
    }
}

@Composable
private fun Kpi(icon: DIcon, color: Color, title: String, value: String, detail: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, color, 46.dp)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, color = SoftText, fontSize = 13.sp, maxLines = 1)
            Text(value, color = ColmadoColors.NavyText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(detail, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun QuickAction(icon: DIcon, color: Color, title: String, detail: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(86.dp).clip(RoundedCornerShape(16.dp)).background(ColmadoColors.Background).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, color, 42.dp)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, color = ColmadoColors.NavyText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = SoftText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Color.White).border(1.dp, Border, RoundedCornerShape(18.dp)).padding(20.dp)) { content() }
}

@Composable
private fun CardHeader(title: String, subtitle: String?) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, color = ColmadoColors.NavyText, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.width(10.dp))
        subtitle?.let { Text(it, color = SoftText, fontSize = 13.sp, modifier = Modifier.padding(bottom = 1.dp)) }
    }
}

@Composable
private fun Empty(text: String) = Text(text, color = SoftText, fontSize = 14.sp, modifier = Modifier.padding(vertical = 18.dp))

@Composable
private fun Link(text: String, onClick: () -> Unit) =
    Text(text, color = ColmadoColors.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(4.dp))
