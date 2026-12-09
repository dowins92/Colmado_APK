package com.example.colmado.ui.elaboracion

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.data.OperationResult
import com.example.colmado.data.OperationsService
import com.example.colmado.data.ProductionService
import com.example.colmado.data.Quantities
import com.example.colmado.data.Qty
import com.example.colmado.data.RecipeSheet
import com.example.colmado.data.SupplyRequestService
import com.example.colmado.data.nowMillis
import com.example.colmado.db.ColmadoDatabase
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.formatDateTime
import com.example.colmado.platform.localDayStart
import com.example.colmado.platform.localMonthStart
import com.example.colmado.session.Session
import com.example.colmado.ui.admin.ActionButton
import com.example.colmado.ui.admin.AdminCard
import com.example.colmado.ui.admin.Field
import com.example.colmado.ui.admin.Notice
import com.example.colmado.ui.admin.SectionTitle
import com.example.colmado.ui.admin.TextLink
import com.example.colmado.ui.almacen.Choice
import com.example.colmado.ui.almacen.ChoiceRow
import com.example.colmado.ui.almacen.Danger
import com.example.colmado.ui.almacen.Muted
import com.example.colmado.ui.almacen.ProductPicker
import com.example.colmado.ui.almacen.Success
import com.example.colmado.ui.almacen.Warning
import com.example.colmado.ui.almacen.centsText
import com.example.colmado.ui.almacen.money
import com.example.colmado.ui.almacen.parseCents
import com.example.colmado.ui.desktop.DIcon
import com.example.colmado.ui.desktop.IconBadge
import com.example.colmado.ui.modules.ModuleTopBar
import com.example.colmado.ui.theme.ColmadoColors

/** Verde del módulo Elaboración. */
val ElabGreen = Color(0xFF1C9A55)
private val ElabGreenLight = Color(0xFF4CC47F)

/** Pantallas del Área de Elaboración. */
enum class ElaboracionFeature(val title: String, val description: String, val icon: DIcon, val adminOnly: Boolean = false) {
    Fichas("Fichas de costo", "Ingredientes, gastos y precio", DIcon.FileText, adminOnly = true),
    Producir("Producir", "Registrar lo elaborado", DIcon.Package),
    Producciones("Producciones", "Historial de lo elaborado", DIcon.Clock),
    Existencias("Existencias", "Lo que hay en elaboración", DIcon.Boxes),
    EnviarVenta("Enviar a venta", "Lo elaborado al área de venta", DIcon.Truck),
    Pedidos("Pedidos", "Materias primas al almacén", DIcon.Cart),
    Reportes("Reportes de producción", "Producido, costos y consumo", DIcon.BarChart, adminOnly = true),
}

/** El administrador ve todo; el elaborador, lo que no tiene costos ni fichas (v12). */
fun ElaboracionFeature.allowedFor(session: Session): Boolean = session.isAdmin || (session.isProducer && !adminOnly)

/** Áreas de elaboración en las que trabaja el usuario: todas (administrador) o la que eligió al entrar. */
internal fun workAreas(session: Session, service: ProductionService) =
    service.productionAreas().filter { session.isAdmin || it.id == session.location?.id }

@Composable
internal fun ElabScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        ModuleTopBar(title, ElabGreen, onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).fillMaxSize().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
        }
    }
}

/** Dibujo del módulo: olla humeante con gorro de cocinero. */
@Composable
fun ElaboracionIllustration(modifier: Modifier = Modifier) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val s = minOf(w, h)
    val cx = w / 2
    // Vapor
    val steam = Stroke(width = s * 0.045f, cap = StrokeCap.Round)
    listOf(-0.16f, 0f, 0.16f).forEach { dx ->
        val p = Path().apply {
            moveTo(cx + dx * s, h * 0.42f)
            cubicTo(cx + (dx - 0.06f) * s, h * 0.34f, cx + (dx + 0.06f) * s, h * 0.28f, cx + dx * s, h * 0.2f)
        }
        drawPath(p, Color.White.copy(alpha = 0.85f), style = steam)
    }
    // Olla
    val potW = s * 0.78f
    val potTop = h * 0.5f
    drawRoundRect(Color(0xFF2B3A55), Offset(cx - potW / 2, potTop), Size(potW, h * 0.4f), CornerRadius(s * 0.08f))
    drawRoundRect(Color(0xFF3E5277), Offset(cx - potW / 2 - s * 0.05f, potTop - s * 0.04f), Size(potW + s * 0.1f, s * 0.09f), CornerRadius(s * 0.04f))
    drawRoundRect(Color(0xFF2B3A55), Offset(cx - potW / 2 - s * 0.14f, potTop + s * 0.08f), Size(s * 0.12f, s * 0.06f), CornerRadius(s * 0.03f))
    drawRoundRect(Color(0xFF2B3A55), Offset(cx + potW / 2 + s * 0.02f, potTop + s * 0.08f), Size(s * 0.12f, s * 0.06f), CornerRadius(s * 0.03f))
    drawRoundRect(ColmadoColors.Orange, Offset(cx - potW * 0.3f, potTop + h * 0.15f), Size(potW * 0.6f, s * 0.05f), CornerRadius(s * 0.025f))
}

// ------------------------------------------------------------------ Inicio del módulo (móvil)

@Composable
fun ElaboracionHome(
    session: Session,
    db: ColmadoDatabase,
    deviceCode: String,
    onOpen: (ElaboracionFeature) -> Unit,
    onGoToSalidas: (() -> Unit)?,
    onBack: () -> Unit,
    /** Elaborador: es su pantalla de inicio (con su nombre, el enlace con la tienda y cerrar sesión). */
    asRoot: Boolean = false,
    onAbout: () -> Unit = {},
    onLogout: () -> Unit = {},
    shopLink: (@Composable () -> Unit)? = null,
) {
    if (asRoot && !com.example.colmado.LocalDesktopShell.current) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
            Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight)) {
                com.example.colmado.ui.components.CompactBrandHeader(session.firstName)
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ElaboracionHomeBody(session, db, deviceCode, onOpen, onGoToSalidas)
                    shopLink?.invoke()
                }
                Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
                com.example.colmado.ui.components.AppFooter(version = com.example.colmado.AppVersion, onAbout = onAbout, onLogout = onLogout)
            }
        }
        return
    }
    ElabScaffold("Elaboración", onBack) { ElaboracionHomeBody(session, db, deviceCode, onOpen, onGoToSalidas) }
}

@Composable
private fun ElaboracionHomeBody(session: Session, db: ColmadoDatabase, deviceCode: String, onOpen: (ElaboracionFeature) -> Unit, onGoToSalidas: (() -> Unit)?) {
    val service = remember { ProductionService(db, deviceCode) }
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    val areas = remember(dataVersion) { workAreas(session, service) }
    // Pedidos por atender (administrador) o pendientes de su área (elaborador)
    val pending = remember(dataVersion) {
        SupplyRequestService(db, deviceCode).pending().count { session.isAdmin || it.location_id == session.location?.id }
    }
    run {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(ElabGreen, ElabGreenLight))).padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Área de Elaboración", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Elabora tus productos con su ficha de costo", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
                }
                ElaboracionIllustration(Modifier.size(76.dp))
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("Almacén", "Elaboración", "Venta").forEachIndexed { i, step ->
                    if (i > 0) Text("  →  ", color = Color.White, fontWeight = FontWeight.Bold)
                    Text(step, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
        if (areas.isEmpty()) Notice(
            if (session.isAdmin) "Primero crea un área de elaboración (cocina, taller…) en Administración › Áreas y almacenes."
            else "No tienes un área de elaboración asignada. Pídesela al administrador.", true,
        )
        if (pending > 0) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFFFF4E5)).clickable { onOpen(ElaboracionFeature.Pedidos) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(DIcon.Bell, ColmadoColors.Orange, 40.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        if (session.isAdmin) (if (pending == 1) "1 pedido por atender" else "$pending pedidos por atender")
                        else (if (pending == 1) "1 pedido esperando al almacén" else "$pending pedidos esperando al almacén"),
                        color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold,
                    )
                    Text(if (session.isAdmin) "Materias primas que piden las áreas de elaboración" else "Toca para verlos", color = Muted, fontSize = 12.sp)
                }
                Text("›", color = ColmadoColors.Orange, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
        ElaboracionFeature.entries.filter { it.allowedFor(session) }.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { f ->
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White).clickable { onOpen(f) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBadge(f.icon, ElabGreen, 44.dp)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(f.title, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(f.description, color = Muted, fontSize = 12.sp)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (session.isAdmin) AdminCard {
            SectionTitle("Mover mercancía", "Las materias primas llegan del almacén con una Salida (o atendiendo un pedido) y lo elaborado va al área de venta con «Enviar a venta».")
            if (onGoToSalidas != null) ActionButton("Ir a Almacén › Salidas", Modifier.fillMaxWidth(), color = ElabGreen, onClick = onGoToSalidas)
        }
    }
}

/** Una pantalla del módulo. */
@Composable
fun ElaboracionFeatureScreen(feature: ElaboracionFeature, session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    when (feature) {
        ElaboracionFeature.Fichas -> RecipesScreen(session, db, deviceCode, onBack)
        ElaboracionFeature.Producir -> ProduceScreen(session, db, deviceCode, onBack)
        ElaboracionFeature.Producciones -> ProductionsScreen(session, db, deviceCode, onBack)
        ElaboracionFeature.Existencias -> ElabStockScreen(session, db, deviceCode, onBack)
        ElaboracionFeature.EnviarVenta -> SendToSaleScreen(session, db, deviceCode, onBack)
        ElaboracionFeature.Pedidos -> SupplyRequestsScreen(session, db, deviceCode, onBack)
        ElaboracionFeature.Reportes -> ProductionReportScreen(db, deviceCode, onBack)
    }
}

// ------------------------------------------------------------------ Fichas de costo

@Composable
private fun RecipesScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ProductionService(db, deviceCode) }
    var version by remember { mutableIntStateOf(0) }
    val sheets = remember(version) { service.sheets() }
    var editing by remember { mutableStateOf<RecipeSheet?>(null) }
    var picking by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    editing?.let { sheet ->
        com.example.colmado.PlatformBackHandler { editing = null }
        RecipeEditor(sheet, service, session, db, deviceCode, onDone = { msg -> notice = msg to false; editing = null; version++ }, onBack = { editing = null; version++ })
        return
    }
    ElabScaffold("Fichas de costo", onBack) {
        notice?.let { Notice(it.first, it.second) }
        AdminCard {
            SectionTitle("¿Qué es una ficha de costo?", "Dice qué materias primas lleva un lote de un producto elaborado, cuánto rinde y los gastos de elaborarlo. Con eso Colmado calcula el costo de cada unidad y un precio sugerido.")
            ActionButton("+ Nueva ficha de costo", Modifier.fillMaxWidth(), color = ElabGreen) { notice = null; picking = true }
        }
        if (sheets.isEmpty()) Text("Aún no hay fichas de costo.", color = Muted)
        sheets.forEach { s ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).clickable { notice = null; editing = s }.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.productName, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("Rinde ${Quantities.format(s.yieldMilli)} ${s.unit} por lote · ${s.items.size} materias primas", color = Muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Costo ${s.unitCostCents.money()}", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                        Text("Sugerido ${s.suggestedPriceCents.money()}", color = ElabGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                val m = s.currentMarginBp
                Text(
                    "Precio actual ${s.priceCents.money()}" + (m?.let { " · margen ${pct(it)}" } ?: ""),
                    color = if (m != null && m < 0) Danger else Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
    if (picking) {
        val ops = remember { OperationsService(db, deviceCode) }
        ProductPicker(ops, db, deviceCode, origin = null, allowCreate = false,
            onPick = { p -> picking = false; editing = sheets.firstOrNull { it.productId == p.id } ?: service.blank(p.id) },
            onCreate = {}, onDismiss = { picking = false })
    }
}

@Composable
private fun RecipeEditor(
    initial: RecipeSheet, service: ProductionService, session: Session, db: ColmadoDatabase, deviceCode: String,
    onDone: (String) -> Unit, onBack: () -> Unit,
) {
    var yieldText by remember { mutableStateOf(Quantities.format(initial.yieldMilli)) }
    var lines by remember { mutableStateOf(initial.items.map { it.productId to Quantities.format(it.qtyMilli) }) }
    var labor by remember { mutableStateOf(initial.laborCents.centsTextOrEmpty()) }
    var energy by remember { mutableStateOf(initial.energyCents.centsTextOrEmpty()) }
    var other by remember { mutableStateOf(initial.otherCents.centsTextOrEmpty()) }
    var margin by remember { mutableStateOf(Quantities.format(initial.marginBp * 10)) }
    var notes by remember { mutableStateOf(initial.notes ?: "") }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    val readOnly = LocalLicenseAccess.current.readOnly

    // La ficha tal como está escrita ahora (para ver el costo al momento)
    val sheet = service.withItems(
        initial.copy(
            yieldMilli = Quantities.parse(yieldText) ?: 0,
            laborCents = parseCents(labor.ifBlank { "0" }) ?: 0,
            energyCents = parseCents(energy.ifBlank { "0" }) ?: 0,
            otherCents = parseCents(other.ifBlank { "0" }) ?: 0,
            marginBp = (Quantities.parse(margin.ifBlank { "0" }) ?: 0) / 10,
            notes = notes,
        ),
        lines.map { (id, q) -> id to (Quantities.parse(q) ?: 0) },
    )

    ElabScaffold(if (initial.id == null) "Nueva ficha" else "Ficha de costo", onBack) {
        AdminCard {
            Text(initial.productName, color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text("Producto elaborado · se vende en ${initial.unit}", color = Muted, fontSize = 13.sp)
            Field("Rinde por lote (${initial.unit})", yieldText, { yieldText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9) }, keyboard = KeyboardType.Decimal)
            Text("Cuánto sale de una vez que se elabora con las cantidades de abajo (p. ej. 10 pizzas).", color = Muted, fontSize = 12.sp)
        }
        AdminCard {
            SectionTitle("Materias primas por lote", "Al costo actual de cada una")
            if (lines.isEmpty()) Text("Añade lo que lleva el producto.", color = Muted, fontSize = 14.sp)
            sheet.items.forEachIndexed { i, item ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${item.unitCostCents.money()} / ${item.unit} · ${item.costCents.money()}", color = Muted, fontSize = 12.sp)
                    }
                    Field("Cantidad (${item.unit})", lines[i].second, { v -> lines = lines.toMutableList().also { it[i] = it[i].first to v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9) } }, Modifier.width(140.dp), keyboard = KeyboardType.Decimal)
                    TextLink("✕", Danger) { lines = lines.filterIndexed { j, _ -> j != i } }
                }
            }
            TextLink("+ Añadir materia prima", ElabGreen) { picking = true }
        }
        AdminCard {
            SectionTitle("Gastos de elaboración por lote", "Lo que cuesta elaborar un lote, además de las materias primas")
            // En el móvil, uno debajo de otro (no caben tres en fila); en el PC, en una fila
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val money: (String) -> String = { it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(10) }
                if (maxWidth < 560.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("Mano de obra", labor, { labor = money(it) }, keyboard = KeyboardType.Decimal)
                        Field("Electricidad / gas", energy, { energy = money(it) }, keyboard = KeyboardType.Decimal)
                        Field("Otros gastos", other, { other = money(it) }, keyboard = KeyboardType.Decimal)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field("Mano de obra", labor, { labor = money(it) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                        Field("Electricidad / gas", energy, { energy = money(it) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                        Field("Otros gastos", other, { other = money(it) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                    }
                }
            }
            Field("Margen de ganancia (%)", margin, { margin = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(7) }, keyboard = KeyboardType.Decimal)
            Field("Notas (opcional: elaboración, conservación…)", notes, { notes = it.take(200) })
        }
        // Resultado de la ficha
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("Costo")
            CostLine("Materias primas del lote", sheet.materialsCents.money())
            CostLine("Gastos del lote", sheet.expensesCents.money())
            CostLine("Costo del lote", sheet.batchCostCents.money(), bold = true)
            CostLine("Costo por ${initial.unit} (rinde ${Quantities.format(sheet.yieldMilli)})", sheet.unitCostCents.money(), bold = true, color = ColmadoColors.Blue)
            CostLine("Precio sugerido (+${pct(sheet.marginBp)})", sheet.suggestedPriceCents.money(), bold = true, color = ElabGreen)
            val m = sheet.currentMarginBp
            CostLine("Precio actual", initial.priceCents.money() + (m?.let { "  (margen ${pct(it)})" } ?: ""), color = if (m != null && m < 0) Danger else ColmadoColors.NavyText)
        }
        Notice(error, true)
        if (!readOnly) {
            ActionButton("Guardar ficha", Modifier.fillMaxWidth(), color = ElabGreen) {
                error = service.save(sheet, session.user.id).fold({ onDone("Ficha de «${initial.productName}» guardada"); null }, { it.message })
            }
            if (initial.id != null) {
                ActionButton("Usar el precio sugerido (${sheet.suggestedPriceCents.money()})", Modifier.fillMaxWidth(), color = ColmadoColors.Blue) {
                    service.save(sheet, session.user.id).onSuccess { id ->
                        service.sheet(id)?.let { service.applySuggestedPrice(it, session.user.id) }
                        onDone("Precio de «${initial.productName}» cambiado a ${sheet.suggestedPriceCents.money()}")
                    }.onFailure { error = it.message }
                }
                TextLink("Quitar esta ficha", Danger) { confirmRemove = true }
            }
        }
    }
    if (picking) {
        val ops = remember { OperationsService(db, deviceCode) }
        ProductPicker(ops, db, deviceCode, origin = null, allowCreate = false,
            onPick = { p -> picking = false; if (lines.none { it.first == p.id }) lines = lines + (p.id to "1") },
            onCreate = {}, onDismiss = { picking = false })
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false }, containerColor = Color.White,
        title = { Text("¿Quitar la ficha?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
        text = { Text("El producto sigue existiendo y las producciones ya registradas no cambian.", color = Muted) },
        confirmButton = { TextButton(onClick = { confirmRemove = false; service.remove(initial.id!!, session.user.id); onDone("Ficha quitada") }) { Text("Quitar", color = Danger, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
    )
}

// ------------------------------------------------------------------ Producir

@Composable
private fun ProduceScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ProductionService(db, deviceCode) }
    var version by remember { mutableIntStateOf(0) }
    val sheets = remember(version) { service.sheets() }
    val areas = remember { workAreas(session, service) }
    var sheetId by rememberSaveable { mutableStateOf<String?>(null) }
    var areaId by rememberSaveable { mutableStateOf(areas.firstOrNull()?.id) }
    var qtyText by rememberSaveable { mutableStateOf("") }
    var actual by remember(sheetId, qtyText) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var notes by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val readOnly = LocalLicenseAccess.current.readOnly
    val sheet = sheets.firstOrNull { it.id == sheetId }
    val qty = Quantities.parse(qtyText) ?: 0

    ElabScaffold("Producir", onBack) {
        notice?.let { Notice(it.first, it.second) }
        if (areas.isEmpty()) { Notice(if (session.isAdmin) "Crea primero un área de elaboración en Administración › Áreas y almacenes." else "No tienes un área de elaboración asignada. Pídesela al administrador.", true); return@ElabScaffold }
        if (sheets.isEmpty()) { Notice(if (session.isAdmin) "Crea primero la ficha de costo del producto en «Fichas de costo»." else "Todavía no hay productos con ficha de costo. El administrador tiene que crearlas.", true); return@ElabScaffold }
        AdminCard {
            ChoiceRow("¿Qué se elaboró?") { sheets.forEach { s -> Choice(s.productName, s.id == sheetId, ElabGreen) { sheetId = s.id; notice = null } } }
            if (areas.size > 1) ChoiceRow("¿Dónde?") { areas.forEach { a -> Choice(a.name, a.id == areaId, ElabGreen) { areaId = a.id } } }
            sheet?.let { s ->
                Field("Cantidad producida (${s.unit})", qtyText, { qtyText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9); notice = null }, keyboard = KeyboardType.Decimal)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..4).forEach { n -> Choice("$n ${if (n == 1) "lote" else "lotes"} (${Quantities.format(s.yieldMilli * n)})", qty == s.yieldMilli * n, ElabGreen) { qtyText = Quantities.format(s.yieldMilli * n) } }
                }
            }
        }
        if (sheet != null && qty > 0 && areaId != null) {
            val needs = remember(sheet, qty, areaId, version) { service.needs(sheet, qty, areaId!!) }
            AdminCard {
                SectionTitle("Materias primas", "Lo que pide la ficha; corrige si se usó otra cantidad")
                needs.forEach { n ->
                    val used = actual[n.productId] ?: Quantities.format(n.plannedMilli)
                    val usedMilli = Quantities.parse(used) ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(n.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Ficha: ${Quantities.format(n.plannedMilli)} ${n.unit} · hay ${Quantities.format(n.availableMilli)}", color = if (n.availableMilli < usedMilli) Danger else Muted, fontSize = 12.sp)
                        }
                        Field("Se usó (${n.unit})", used, { v -> actual = actual + (n.productId to v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9)) }, Modifier.width(140.dp), keyboard = KeyboardType.Decimal)
                    }
                }
                val consumed = needs.associate { it.productId to (Quantities.parse(actual[it.productId] ?: Quantities.format(it.plannedMilli)) ?: 0) }
                val materials = needs.sumOf { (consumed[it.productId] ?: 0) * it.unitCostCents / Qty.ONE }
                val expenses = sheet.expensesCents * qty / sheet.yieldMilli
                // El elaborador no ve costos (v12)
                if (session.isAdmin) {
                    CostLine("Costo de lo producido", (materials + expenses).money(), bold = true)
                    CostLine("Costo por ${sheet.unit}", ((materials + expenses) * Qty.ONE / qty).money(), bold = true, color = ColmadoColors.Blue)
                }
                if (needs.any { it.availableMilli < (consumed[it.productId] ?: 0) }) Text(
                    if (session.isAdmin) "Falta mercancía en el área: envíala primero desde el almacén (Almacén › Salidas)."
                    else "Falta mercancía en el área: pídela al almacén en «Pedidos».",
                    color = Danger, fontSize = 13.sp,
                )
                Field("Notas (opcional)", notes, { notes = it.take(120) })
                if (!readOnly) ActionButton("Registrar producción", Modifier.fillMaxWidth(), color = ElabGreen) {
                    when (val r = service.produce(sheet, areaId!!, qty, consumed, session.user.id, notes)) {
                        is OperationResult.Done -> { notice = "${r.number}: ${Quantities.format(qty)} ${sheet.unit} de ${sheet.productName} registrados" to false; qtyText = ""; notes = ""; version++ }
                        is OperationResult.Failed -> notice = r.message to true
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Producciones

private val periods = listOf("Hoy", "7 días", "Este mes", "Todo")
private fun range(i: Int): Pair<Long, Long> {
    val now = nowMillis()
    return when (i) {
        0 -> localDayStart(now) to localDayStart(now, 1)
        1 -> localDayStart(now, -6) to localDayStart(now, 1)
        2 -> localMonthStart(now) to localMonthStart(now, 1)
        else -> 0L to Long.MAX_VALUE
    }
}

@Composable
private fun ProductionsScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ProductionService(db, deviceCode) }
    val ops = remember { OperationsService(db, deviceCode) }
    var period by rememberSaveable { mutableIntStateOf(1) }
    var version by remember { mutableIntStateOf(0) }
    val areaIds = remember { workAreas(session, service).map { it.id }.toSet() }
    val list = remember(period, version) { range(period).let { (f, t) -> service.productions(f, t) }.filter { session.isAdmin || it.locationId in areaIds } }
    var toCancel by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    ElabScaffold("Producciones", onBack) {
        notice?.let { Notice(it.first, it.second) }
        ChoiceRow(null) { periods.forEachIndexed { i, p -> Choice(p, i == period, ElabGreen) { period = i } } }
        if (list.isEmpty()) Text("No hay producciones en este período.", color = Muted)
        list.forEach { r ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${Quantities.format(r.qtyMilli)} ${r.unit} · ${r.productName}", color = if (r.cancelled) Muted else ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                        Text("${r.number} · ${r.location} · ${formatDateTime(r.at)} · ${r.user}", color = Muted, fontSize = 12.sp)
                    }
                    if (r.cancelled) Text("Anulada", color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    else if (session.isAdmin) Text("${r.unitCostCents.money()} c/u", color = ColmadoColors.Blue, fontWeight = FontWeight.Bold)
                }
                if (!r.cancelled && session.isAdmin) TextLink("Anular", Danger) { toCancel = r.documentId }
            }
        }
    }
    toCancel?.let { id ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { toCancel = null }, containerColor = Color.White,
            title = { Text("¿Anular la producción?", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
            text = { Column { Text("Las materias primas vuelven al área y se quita lo producido (si todavía está allí).", color = Muted); Field("Motivo", reason, { reason = it.take(80) }) } },
            confirmButton = {
                TextButton(onClick = {
                    val r = ops.cancel(id, session.user.id, reason.ifBlank { "Anulada" })
                    notice = when (r) { is OperationResult.Done -> "Producción ${r.number} anulada" to false; is OperationResult.Failed -> r.message to true }
                    toCancel = null; version++
                }) { Text("Anular", color = Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { toCancel = null }) { Text("Volver") } },
        )
    }
}

// ------------------------------------------------------------------ Existencias

@Composable
private fun ElabStockScreen(session: Session, db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ProductionService(db, deviceCode) }
    val areas = remember { workAreas(session, service) }
    val elaborated = remember { service.sheets().map { it.productId }.toSet() }
    ElabScaffold("Existencias en elaboración", onBack) {
        if (areas.isEmpty()) Notice(if (session.isAdmin) "Crea primero un área de elaboración en Administración › Áreas y almacenes." else "No tienes un área de elaboración asignada.", true)
        areas.forEach { a ->
            val rows = remember(a.id) { db.stockQueries.productsWithStock(a.id).executeAsList().filter { it.qty_milli != 0L } }
            AdminCard {
                SectionTitle(a.name, if (session.isAdmin) "Valor al costo: ${rows.sumOf { it.qty_milli * it.cost_cents / Qty.ONE }.money()}" else null)
                if (rows.isEmpty()) Text("Sin existencias.", color = Muted, fontSize = 14.sp)
                rows.sortedWith(compareBy({ it.id !in elaborated }, { it.name.lowercase() })).forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, color = ColmadoColors.NavyText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (p.id in elaborated) Text("Elaborado  ", color = ElabGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(Quantities.format(p.qty_milli), color = if (p.qty_milli < 0) Danger else ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Reportes

@Composable
private fun ProductionReportScreen(db: ColmadoDatabase, deviceCode: String, onBack: () -> Unit) {
    val service = remember { ProductionService(db, deviceCode) }
    var period by rememberSaveable { mutableIntStateOf(2) }
    val report = remember(period) { range(period).let { (f, t) -> service.report(f, t) } }
    ElabScaffold("Reportes de producción", onBack) {
        ChoiceRow(null) { periods.forEachIndexed { i, p -> Choice(p, i == period, ElabGreen) { period = i } } }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Costo de lo producido", report.producedCostCents.money(), ColmadoColors.Blue, Modifier.weight(1f))
            val d = report.differenceCostCents
            Stat(if (d > 0) "Consumo de más" else "Consumo de menos", d.let { if (it < 0) -it else it }.money(), if (d > 0) Danger else Success, Modifier.weight(1f))
        }
        AdminCard {
            SectionTitle("Producido", "Cantidad y costo de cada producto elaborado")
            if (report.produced.isEmpty()) Text("No hay producción en este período.", color = Muted)
            report.produced.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${Quantities.format(p.qtyMilli)} ${p.unit} en ${p.batches} ${if (p.batches == 1) "producción" else "producciones"} · ${p.unitCostCents.money()} c/u", color = Muted, fontSize = 12.sp)
                    }
                    Text(p.costCents.money(), color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold)
                }
            }
        }
        AdminCard {
            SectionTitle("Consumo de materias primas", "Lo que pedían las fichas frente a lo que se usó de verdad")
            if (report.consumption.isEmpty()) Text("Sin consumo en este período.", color = Muted)
            report.consumption.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Ficha ${Quantities.format(c.plannedMilli)} · real ${Quantities.format(c.actualMilli)} ${c.unit}", color = Muted, fontSize = 12.sp)
                    }
                    val d = c.differenceMilli
                    Text(
                        if (d == 0L) "Igual" else (if (d > 0) "+" else "") + Quantities.format(d) + " " + c.unit,
                        color = when { d > 0 -> Danger; d < 0 -> Warning; else -> Success }, fontWeight = FontWeight.Bold, textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Piezas

@Composable
private fun CostLine(label: String, value: String, bold: Boolean = false, color: Color = ColmadoColors.NavyText) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = if (bold) 16.sp else 14.sp, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold)
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp)) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, color = color, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** 3000 → «30 %», 250 → «2,5 %». */
private fun pct(bp: Long): String = Quantities.format(bp * 10) + " %"

private fun Long.centsTextOrEmpty(): String = if (this == 0L) "" else centsText()
