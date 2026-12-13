package com.example.colmado.ui.ventas.mostrador

import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.colmado.PlatformBackHandler
import com.example.colmado.licensing.LicenseAccess
import com.example.colmado.session.LocalSession
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.data.CurrencyPurchaseService
import com.example.colmado.data.SellerPermission
import com.example.colmado.ui.components.AdminIcon
import com.example.colmado.ui.components.AdminIconArt
import com.example.colmado.ui.components.BarcodeIcon
import com.example.colmado.ui.components.CartIcon
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.ClockIcon
import com.example.colmado.ui.components.ProductArt
import com.example.colmado.ui.components.SearchIcon
import com.example.colmado.ui.theme.ColmadoColors
import kotlinx.coroutines.delay

/** Lo que necesita el Mostrador para comprar divisas: servicio, área de la caja y moneda base. */
class CurrencyPurchaseContext(val service: CurrencyPurchaseService, val locationId: String, val baseCode: String)

/** Punto de venta: catálogo, carrito y cobro en una sola pantalla. */
@Composable
fun MostradorScreen(
    onBack: () -> Unit,
    purchases: CurrencyPurchaseContext? = null,
    store: MostradorStore? = null,
    userId: String? = null,
    /** Móvil de venta: enlace con la tienda (indicador y botón para escanear el código). */
    shopLink: com.example.colmado.platform.ShopGuestController? = null,
    vm: MostradorViewModel = viewModel(key = (store?.locationId ?: "sin-area") + "|" + userId) { MostradorViewModel(store, userId) },
) {
    var cartOpen by rememberSaveable { mutableStateOf(false) }
    var showSuspended by remember { mutableStateOf(false) }
    var showBuyCurrency by remember { mutableStateOf(false) }
    val session = LocalSession.current
    val canBuyCurrency = purchases != null && session?.can(SellerPermission.BUY_CURRENCY) == true
    // Existencias al día: lo que llega por sincronización (salidas de la dueña) aparece solo
    val dataVersion = com.example.colmado.data.rememberDataVersion()
    LaunchedEffect(vm, dataVersion) { vm.reload() } // precios y existencias de otros equipos

    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        val wide = maxWidth >= 840.dp
        // En móvil, "atrás" cierra primero el carrito
        PlatformBackHandler(enabled = cartOpen && !wide) { cartOpen = false }

        Column(Modifier.fillMaxSize()) {
            MostradorTopBar(
                pointOfSale = vm.pointOfSale,
                suspendedCount = vm.suspended.size,
                onBack = onBack,
                onOpenSuspended = { showSuspended = true },
                onBuyCurrency = if (canBuyCurrency && (store == null || vm.cashOpen)) ({ showBuyCurrency = true }) else null,
                shopLink = shopLink,
            )
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Catalog(vm, Modifier.weight(0.65f).fillMaxHeight(), bottomPadding = 16.dp, minCardWidth = 180.dp)
                    CartPanel(
                        vm,
                        Modifier
                            .weight(0.35f)
                            .fillMaxHeight()
                            .shadow(8.dp)
                            .background(Color.White)
                            .navigationBarsPadding(),
                    )
                }
            } else {
                Box(Modifier.fillMaxSize()) {
                    Catalog(vm, Modifier.fillMaxSize(), bottomPadding = 96.dp)
                    CartBar(
                        items = vm.itemCount,
                        total = vm.total,
                        onClick = { cartOpen = true },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        if (!wide) {
            // Carrito como hoja inferior sobre el catálogo
            AnimatedVisibility(cartOpen, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(remember { MutableInteractionSource() }, null) { cartOpen = false }
                )
            }
            AnimatedVisibility(
                cartOpen,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                CartPanel(
                    vm,
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.92f)
                        .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                        .background(Color.White)
                        .clickable(remember { MutableInteractionSource() }, null) {}
                        .navigationBarsPadding(),
                    onClose = { cartOpen = false },
                )
            }
        }

        // Sin caja abierta no se vende: se pide abrirla (o esperar a que llegue de otro móvil)
        if (store != null && !vm.cashOpen) {
            Box(
                Modifier.fillMaxSize().padding(top = 96.dp).background(ColmadoColors.Background)
                    .clickable(remember { MutableInteractionSource() }, null) {}, // no deja pasar toques al catálogo
                contentAlignment = Alignment.TopCenter,
            ) {
                OpenCashPanel(vm.pointOfSale, readOnly = LocalLicenseAccess.current.readOnly, onOpen = vm::openCash)
            }
        }
        MessageBanner(vm.message, onDismiss = { vm.message = null }, modifier = Modifier.align(Alignment.TopCenter))
        // Sin sueltos pero con cajas en el área: desagregar una (queda el documento DES-…)
        vm.unbundleOffer?.let { (product, info) ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { vm.unbundleOffer = null }, containerColor = Color.White,
                title = { androidx.compose.material3.Text("No quedan sueltos", color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold) },
                text = {
                    androidx.compose.material3.Text(
                        "No quedan unidades de «${product.name}». ¿Desagregar 1 ${info.boxUnit} de «${info.boxName}»? Entrarán ${com.example.colmado.data.Quantities.format(info.unitsMilli)} ${info.looseUnit} y se añadirá una a la venta.",
                        color = ColmadoColors.NavyText,
                    )
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.confirmUnbundle() }) { androidx.compose.material3.Text("Desagregar 1 ${info.boxUnit}", fontWeight = FontWeight.Bold) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { vm.unbundleOffer = null }) { androidx.compose.material3.Text("Cancelar") } },
            )
        }
    }

    if (showSuspended) {
        SuspendedSalesDialog(
            sales = vm.suspended,
            onResume = { vm.resume(it); showSuspended = false; cartOpen = true },
            onDismiss = { showSuspended = false },
        )
    }
    if (showBuyCurrency && purchases != null && session != null) {
        BuyCurrencyDialog(
            service = purchases.service,
            userId = session.user.id,
            locationId = purchases.locationId,
            baseCode = purchases.baseCode,
            readOnly = LocalLicenseAccess.current.readOnly,
            onDismiss = { showBuyCurrency = false },
        )
    }
    val business = LocalLicenseAccess.current.license?.business
    var printing by remember { mutableStateOf<com.example.colmado.data.Receipt?>(null) }
    vm.lastSale?.let { sale ->
        SaleCompletedDialog(
            sale = sale,
            onPrint = {
                printing = sale.receipt(business, vm.pointOfSale, session?.user?.name, com.example.colmado.platform.formatDateTime(com.example.colmado.data.nowMillis()))
            },
            onDone = { vm.lastSale = null; cartOpen = false },
        )
    }
    printing?.let { com.example.colmado.ui.components.PrintReceiptDialog(it) { printing = null } }
}

@Composable
private fun MostradorTopBar(
    pointOfSale: String,
    suspendedCount: Int,
    onBack: () -> Unit,
    onOpenSuspended: () -> Unit,
    onBuyCurrency: (() -> Unit)?,
    shopLink: com.example.colmado.platform.ShopGuestController? = null,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(ColmadoColors.Navy)
                .statusBarsPadding()
                .height(64.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Chevron(Modifier.size(24.dp), pointsLeft = true) }
            Column(Modifier.weight(1f)) {
                Text("Mostrador", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("$pointOfSale · Punto de venta", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            // Enlace con la tienda: siempre a mano para el vendedor (verde = al día; si no, toca para escanear)
            shopLink?.let { g ->
                val status = g.state.value.status
                val ok = status is com.example.colmado.platform.ShopGuestStatus.Connected
                val busy = status is com.example.colmado.platform.ShopGuestStatus.Working || status is com.example.colmado.platform.ShopGuestStatus.Reconnecting
                Row(
                    Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50))
                        .background(if (ok) Color(0xFF1FA34A) else if (busy) Color(0xFFE08A00) else Color.White)
                        .clickable(enabled = !ok && !busy) { g.scanAndConnect() }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (ok) "● Al día" else if (busy) "● Buscando" else "Conectar",
                        color = if (ok || busy) Color.White else ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (suspendedCount > 0) {
                Row(
                    Modifier
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ColmadoColors.Orange)
                        .clickable(onClick = onOpenSuspended)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ClockIcon(Modifier.size(16.dp))
                    Text("En espera · $suspendedCount", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (onBuyCurrency != null) {
                Row(
                    Modifier
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .clickable(onClick = onBuyCurrency)
                        .padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AdminIconArt(AdminIcon.Currency, Modifier.size(24.dp))
                    Text("Divisas", color = ColmadoColors.NavyText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(ColmadoColors.Blue))
    }
}

/** Zona de productos: buscador, filtros y tarjetas. */
@Composable
private fun Catalog(
    vm: MostradorViewModel,
    modifier: Modifier,
    bottomPadding: androidx.compose.ui.unit.Dp,
    minCardWidth: androidx.compose.ui.unit.Dp = 150.dp,
) {
    val readOnly = LocalLicenseAccess.current.readOnly
    // Lector con la cámara: cada código leído entra en la venta y la cámara se vuelve a abrir
    val scanner = com.example.colmado.platform.rememberBarcodeScanner { vm.onBarcode(it) }
    val onScan = {
        if (scanner.available) scanner.scan("Apunta al código de barras del producto", continuous = true)
        else vm.message = "En el PC usa un lector de códigos USB: con el cursor en el buscador, escanea el producto"
    }
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = vm::onTyped,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Buscar producto o código…") },
                leadingIcon = { SearchIcon(Modifier.size(20.dp)) },
                // Limpiar la búsqueda de un toque
                trailingIcon = if (vm.query.isNotEmpty()) ({ com.example.colmado.ui.admin.ClearButton { vm.query = "" } }) else null,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White,
                    focusedBorderColor = ColmadoColors.Blue,
                    unfocusedBorderColor = Color(0xFFD5DFEF),
                ),
            )
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ColmadoColors.Blue)
                    .clickable(onClick = onScan),
                contentAlignment = Alignment.Center,
            ) { BarcodeIcon(Modifier.size(28.dp)) }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { FilterChip("Todos", vm.category == null) { vm.category = null } }
            items(vm.categories, key = { it.first }) { (id, name) ->
                FilterChip(name, vm.category == id) { vm.category = if (vm.category == id) null else id }
            }
            item { FilterChip("★ Favoritos", vm.onlyFavorites, ColmadoColors.Orange) { vm.onlyFavorites = !vm.onlyFavorites } }
            item { FilterChip("Disponibles", vm.onlyAvailable, Color(0xFF1FA34A)) { vm.onlyAvailable = !vm.onlyAvailable } }
        }
        if (vm.filtered.isEmpty()) {
            Text(
                "No hay productos que coincidan con la búsqueda.",
                color = ColmadoColors.NavyText.copy(alpha = 0.6f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = minCardWidth),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(vm.filtered, key = { it.id }) { product ->
                ProductCard(product, inCart = vm.qtyOf(product)) {
                    if (readOnly) vm.message = LicenseAccess.READ_ONLY_MESSAGE else vm.add(product)
                }
            }
        }
    }
}

@Composable
internal fun FilterChip(text: String, selected: Boolean, accent: Color = ColmadoColors.Blue, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.White else ColmadoColors.NavyText,
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else Color.White)
            .border(BorderStroke(1.dp, if (selected) accent else Color(0xFFD5DFEF)), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** Tarjeta de producto: un toque lo agrega al carrito. */
@Composable
private fun ProductCard(product: Product, inCart: Long, onAdd: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .shadow(3.dp, shape)
            .clip(shape)
            .background(Color.White)
            .border(BorderStroke(2.dp, if (inCart > 0) ColmadoColors.Blue else Color.Transparent), shape)
            .clickable(onClick = onAdd)
            .alpha(if (product.soldOut) 0.55f else 1f)
    ) {
        Box(
            Modifier.fillMaxWidth().height(100.dp).background(product.color.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            ProductArt(product.shape, product.color, Modifier.size(78.dp))
            if (product.favorite) {
                Text("★", color = ColmadoColors.Orange, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            if (inCart > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape).background(ColmadoColors.Blue),
                    contentAlignment = Alignment.Center,
                ) { Text(com.example.colmado.data.Quantities.format(inCart), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
            if (product.soldOut) {
                Text(
                    "AGOTADO",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .rotate(-12f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFD93025))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                product.name,
                color = ColmadoColors.NavyText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                Text(product.priceCents.money(), color = ColmadoColors.Blue, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(" / ${product.unit}", color = ColmadoColors.NavyText.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 2.dp))
                Spacer(Modifier.weight(1f))
                if (!product.soldOut) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).background(ColmadoColors.Blue),
                        contentAlignment = Alignment.Center,
                    ) { Text("+", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                }
            }
            StockLabel(product)
        }
    }
}

@Composable
private fun StockLabel(product: Product) {
    val (text, color) = when {
        product.soldOut -> "Sin existencias" to Color(0xFFD93025)
        product.lowStock -> "Quedan ${product.stockText}" to Color(0xFFE08A00)
        else -> "En stock: ${product.stockText}" to Color(0xFF1FA34A)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Barra inferior (móvil): resumen del carrito y acceso al detalle. */
@Composable
private fun CartBar(items: Int, total: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .navigationBarsPadding()
            .padding(12.dp)
            .fillMaxWidth()
            .height(64.dp)
            .shadow(10.dp, shape)
            .clip(shape)
            .background(ColmadoColors.Navy)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            CartIcon(Modifier.size(32.dp))
            if (items > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(ColmadoColors.Orange),
                    contentAlignment = Alignment.Center,
                ) { Text("$items", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                if (items == 0) "Carrito vacío" else "$items ${if (items == 1) "producto" else "productos"}",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 13.sp,
            )
            Text(total.money(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(ColmadoColors.Orange).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ver venta", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Chevron(Modifier.padding(start = 2.dp).size(18.dp).rotate(-90f))
        }
    }
}

/** Aviso breve en la parte superior que se oculta solo. */
@Composable
private fun MessageBanner(message: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(2500)
            onDismiss()
        }
    }
    AnimatedVisibility(
        message != null,
        modifier = modifier.statusBarsPadding().padding(top = 76.dp, start = 16.dp, end = 16.dp),
        enter = fadeIn() + slideInVertically(),
        exit = fadeOut(),
    ) {
        Text(
            message.orEmpty(),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .shadow(8.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(ColmadoColors.NavyText)
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .width(300.dp),
        )
    }
}

/** Caja cerrada: hay que abrirla con el fondo inicial antes de vender. */
@Composable
private fun OpenCashPanel(area: String, readOnly: Boolean, onOpen: (String) -> Unit) {
    var fondo by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.padding(20.dp).widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("La caja está cerrada", color = ColmadoColors.NavyText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Para vender en $area hay que abrir la caja con el dinero que hay al empezar (el fondo).",
            color = ColmadoColors.InkLight, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        OutlinedTextField(
            value = fondo,
            onValueChange = { t -> fondo = t.filter { it.isDigit() || it == ',' || it == '.' }.take(10) },
            label = { Text("Fondo inicial (efectivo)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp))
                .background(if (readOnly) Color(0xFFF3C9A3) else ColmadoColors.Orange)
                .clickable(enabled = !readOnly) { onOpen(fondo) },
            contentAlignment = Alignment.Center,
        ) { Text(if (readOnly) "Solo lectura · licencia vencida" else "Abrir caja", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
        Text(
            "Si la caja ya se abrió en otro móvil del negocio, aparecerá aquí sola al sincronizar.",
            color = ColmadoColors.InkLight, fontSize = 12.sp, textAlign = TextAlign.Center,
        )
    }
}
