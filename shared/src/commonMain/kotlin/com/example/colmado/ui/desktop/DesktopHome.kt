package com.example.colmado.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.AlertsService
import com.example.colmado.data.CashService
import com.example.colmado.data.CustomerService
import com.example.colmado.data.SalesService
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.todayIso
import com.example.colmado.session.Session
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.ventas.mostrador.money
import kotlinx.coroutines.delay

/** Inicio del PC: el resumen del día y el acceso al Mostrador. */
@Composable
fun DesktopHome(
    session: Session,
    db: ColmadoDatabase,
    deviceCode: String,
    onMostrador: () -> Unit,
    onCash: () -> Unit,
    onAlerts: (() -> Unit)?,
    onCustomers: () -> Unit,
    onSales: () -> Unit,
) {
    var tick by remember { mutableIntStateOf(0) }
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    LaunchedEffect(dataVersion) { tick++ } // llegan ventas de los móviles
    val areaId = if (session.isAdmin) null else session.location?.id
    val today = remember(tick) {
        val sales = SalesService(db, deviceCode)
        sales.summary(sales.sales(localDayStart(nowMillis()), localDayStart(nowMillis(), 1), areaId))
    }
    val cash = remember(tick) { CashService(db, deviceCode).openSessions().filter { areaId == null || it.location_id == areaId } }
    val alerts = remember(tick) { if (session.isAdmin) AlertsService(db, deviceCode).count(todayIso()) else 0 }
    val debt = remember(tick) { CustomerService(db, deviceCode).totalDebtCents() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Hola, ${session.firstName}", color = ColmadoColors.NavyText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Tile("Ventas de hoy", today.totalCents.money(), "${today.count} ventas", ColmadoColors.Blue, Modifier.weight(1f), onSales)
            Tile(
                "Caja", if (cash.isEmpty()) "Cerrada" else "Abierta",
                if (cash.isEmpty()) "Ábrela en el Mostrador para vender" else "${cash.size} ${if (cash.size == 1) "caja abierta" else "cajas abiertas"}",
                if (cash.isEmpty()) Color(0xFF6B7A99) else Color(0xFF1FA34A), Modifier.weight(1f), onCash,
            )
            Tile("Fiado por cobrar", debt.money(), "Clientes que deben", Color(0xFFD93025), Modifier.weight(1f), onCustomers)
            if (onAlerts != null) Tile("Alertas", alerts.toString(), if (alerts == 0) "Todo en orden" else "Revisa el almacén", ColmadoColors.Orange, Modifier.weight(1f), onAlerts)
        }
        Box(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().height(84.dp).clip(RoundedCornerShape(20.dp)).background(ColmadoColors.Orange).clickable(onClick = onMostrador),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Abrir el Mostrador", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text("Vender con el ratón, el teclado o un lector de códigos USB", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Tile(title: String, value: String, detail: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color.White).clickable(onClick = onClick).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(color))
        Text(title, color = Color(0xFF6B7A99), fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        Text(value, color = ColmadoColors.NavyText, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(detail, color = Color(0xFF6B7A99), fontSize = 13.sp)
    }
}
