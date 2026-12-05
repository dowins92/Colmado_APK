package com.example.colmado.ui.ventas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.AppVersion
import com.example.colmado.ui.components.AppFooter
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.CompactBrandHeader
import com.example.colmado.ui.components.PosIllustration
import com.example.colmado.ui.components.SpeedCart
import com.example.colmado.ui.components.VentasIcon
import com.example.colmado.ui.components.VentasIconArt
import com.example.colmado.ui.theme.ColmadoColors

/** Menú principal del Área de Venta. */
@Composable
fun VentasHomeScreen(
    userName: String,
    onOpenFeature: (VentasFeature) -> Unit,
    onOpenAlmacen: () -> Unit,
    onAbout: () -> Unit,
    onLogout: () -> Unit,
    isAllowed: (VentasFeature) -> Boolean = { true },
    showAlmacen: Boolean = true,
    /** Móvil de venta: enlace con la tienda a la vista. */
    shopLink: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .fillMaxWidth()
                .heightIn(min = maxHeight),
        ) {
            CompactBrandHeader(userName)
            VentasPanel(
                onOpenFeature = onOpenFeature,
                onOpenAlmacen = onOpenAlmacen,
                isAllowed = isAllowed,
                showAlmacen = showAlmacen,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp),
            )
            shopLink?.let { Box(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp)) { it() } }
            Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
            AppFooter(version = AppVersion, onAbout = onAbout, onLogout = onLogout)
        }
    }
}

@Composable
private fun VentasPanel(
    onOpenFeature: (VentasFeature) -> Unit,
    onOpenAlmacen: () -> Unit,
    isAllowed: (VentasFeature) -> Boolean,
    showAlmacen: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(6.dp, shape, spotColor = ColmadoColors.Blue)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF1652C2), ColmadoColors.Blue)))
            .border(BorderStroke(2.dp, ColmadoColors.Blue), shape)
    ) {
        // Cabecera del módulo
        Row(
            Modifier.fillMaxWidth().height(92.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpeedCart(Modifier.size(width = 50.dp, height = 44.dp), speedLines = false)
            Box(
                Modifier.padding(horizontal = 12.dp).width(1.5.dp).height(50.dp)
                    .background(Color.White.copy(alpha = 0.7f))
            )
            Column(Modifier.weight(1f)) {
                BasicText(
                    "Área de Venta",
                    style = TextStyle(color = Color.White, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 28.sp),
                )
                BasicText(
                    "Atiende a tus clientes en segundos",
                    style = TextStyle(color = Color.White, fontStyle = FontStyle.Italic),
                    maxLines = 2,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 13.sp),
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 3.dp, end = 3.dp, bottom = 3.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(ColmadoColors.Background)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Solo se muestra lo que el usuario puede usar (los vendedores, según sus permisos)
            if (isAllowed(VentasFeature.Mostrador)) MostradorHero { onOpenFeature(VentasFeature.Mostrador) }
            val tiles: List<Pair<VentasIcon, Triple<String, String, () -> Unit>>> =
                VentasFeature.entries.drop(1).filter(isAllowed)
                    .map { f -> f.icon to Triple(f.title, f.description) { onOpenFeature(f) } } +
                    (if (showAlmacen) listOf(VentasIcon.Almacen to Triple("Almacén", "Ir al inventario", onOpenAlmacen)) else emptyList())
            tiles.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (icon, info) ->
                        val (title, desc, action) = info
                        val accent = if (icon == VentasIcon.Almacen) ColmadoColors.Orange else ColmadoColors.Blue
                        FeatureTile(icon, title, desc, accent, Modifier.weight(1f), action)
                    }
                    // Filas incompletas: mantienen el mismo ancho de tarjeta
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Tarjeta destacada del Mostrador: es el corazón del módulo. */
@Composable
private fun MostradorHero(onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .shadow(4.dp, shape)
            .clip(shape)
            .background(Color.White)
            .clickable(onClick = onClick)
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                ColmadoColors.Blue.copy(alpha = 0.10f),
                radius = size.height * 0.95f,
                center = Offset(size.width * 0.86f, size.height * 0.9f),
            )
        }
        PosIllustration(
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.46f).fillMaxHeight().padding(10.dp)
        )
        Column(
            Modifier.fillMaxWidth(0.58f).fillMaxHeight().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Mostrador", color = ColmadoColors.NavyText, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Punto de venta: toca un producto, cobra y listo.",
                    color = ColmadoColors.NavyText.copy(alpha = 0.75f),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                )
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(ColmadoColors.Orange)
                    .padding(start = 16.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Abrir mostrador", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Chevron(Modifier.padding(start = 4.dp).size(18.dp))
            }
        }
    }
}

@Composable
private fun FeatureTile(
    icon: VentasIcon,
    title: String,
    description: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .shadow(3.dp, shape)
            .clip(shape)
            .background(Color.White)
            .clickable(onClick = onClick)
    ) {
        Chevron(
            Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 6.dp).size(16.dp),
            color = accent,
        )
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VentasIconArt(icon, Modifier.size(52.dp))
            BasicText(
                title,
                style = TextStyle(color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp),
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(20.dp),
            )
            Text(
                description,
                color = ColmadoColors.NavyText,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                textAlign = TextAlign.Center,
                minLines = 2,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}
