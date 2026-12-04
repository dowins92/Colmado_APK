package com.example.colmado.ui.almacen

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.components.AlmacenGroupIcon
import com.example.colmado.ui.components.AppFooter
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.CompactBrandHeader
import com.example.colmado.ui.components.PosIllustration
import com.example.colmado.ui.components.ShelvesIllustration
import com.example.colmado.ui.components.SpeedCart
import com.example.colmado.ui.components.WarehouseBadge
import com.example.colmado.ui.theme.ColmadoColors

/** Menú principal del módulo Almacén. */
@Composable
fun AlmacenHomeScreen(
    userName: String,
    onOpenVenta: () -> Unit,
    onOpenGroup: (AlmacenGroup) -> Unit,
    onAbout: () -> Unit,
    onLogout: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .fillMaxWidth()
                .heightIn(min = maxHeight),
        ) {
            CompactBrandHeader(userName)
            Column(
                Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                VentaBanner(onOpenVenta)
                AlmacenPanel(onOpenGroup)
            }
            Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
            AppFooter(version = com.example.colmado.AppVersion, onAbout = onAbout, onLogout = onLogout)
        }
    }
}

/** Acceso directo al Área de Venta. */
@Composable
private fun VentaBanner(onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(168.dp)
            .shadow(8.dp, shape, spotColor = ColmadoColors.Blue)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Color(0xFF1652C2), ColmadoColors.Blue)))
            .clickable(onClick = onClick)
    ) {
        // Zona derecha más clara con borde curvo
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val p = Path().apply {
                moveTo(w * 0.62f, 0f)
                cubicTo(w * 0.5f, h * 0.3f, w * 0.5f, h * 0.8f, w * 0.42f, h)
                lineTo(w, h); lineTo(w, 0f); close()
            }
            drawPath(p, Color.White.copy(alpha = 0.1f))
        }
        PosIllustration(
            Modifier
                .align(Alignment.BottomEnd)
                .fillMaxWidth(0.5f)
                .fillMaxHeight(0.82f)
                .padding(end = 6.dp, bottom = 10.dp)
        )
        Column(
            Modifier
                .fillMaxWidth(0.56f)
                .padding(start = 16.dp, top = 16.dp, bottom = 14.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpeedCart(Modifier.size(width = 40.dp, height = 36.dp), speedLines = false)
                Spacer(Modifier.width(10.dp))
                BasicText(
                    "Área de\nVenta",
                    style = TextStyle(color = Color.White, fontWeight = FontWeight.ExtraBold, lineHeight = 1.05.em),
                    maxLines = 2,
                    autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 28.sp),
                )
            }
            BasicText(
                "Realiza tus ventas de forma rápida y sencilla",
                style = TextStyle(color = Color.White, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium),
                maxLines = 2,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp),
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Ingresar", color = ColmadoColors.NavyText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Chevron(Modifier.padding(start = 4.dp).size(18.dp), color = ColmadoColors.NavyText)
            }
        }
    }
}

/** Panel naranja con las seis agrupaciones de Almacén. */
@Composable
private fun AlmacenPanel(onOpenGroup: (AlmacenGroup) -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(6.dp, shape, spotColor = ColmadoColors.Orange)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(ColmadoColors.OrangeDark, ColmadoColors.Orange)))
            .border(BorderStroke(2.dp, ColmadoColors.Orange), shape)
    ) {
        Row(
            Modifier.fillMaxWidth().height(96.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WarehouseBadge(Modifier.size(52.dp), background = ColmadoColors.OrangeDark)
            Box(
                Modifier.padding(horizontal = 12.dp).width(1.5.dp).height(52.dp)
                    .background(Color.White.copy(alpha = 0.7f))
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "Almacén",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic,
                )
                BasicText(
                    "Controla tu inventario y movimientos",
                    style = TextStyle(color = Color.White, fontStyle = FontStyle.Italic),
                    maxLines = 2,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 13.sp),
                )
            }
            ShelvesIllustration(Modifier.width(100.dp).fillMaxHeight().padding(top = 12.dp, end = 12.dp))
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
            AlmacenGroup.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { group ->
                        GroupTile(group, Modifier.weight(1f)) { onOpenGroup(group) }
                    }
                    // Filas incompletas: mismo ancho de tarjeta
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun GroupTile(group: AlmacenGroup, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
            color = ColmadoColors.Orange,
        )
        GroupTileContent(group)
    }
}

@Composable
private fun GroupTileContent(group: AlmacenGroup) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AlmacenGroupIcon(group.icon, Modifier.size(56.dp))
        BasicText(
            group.title,
            style = TextStyle(
                color = ColmadoColors.NavyText,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 16.sp),
            // Altura fija para que todas las tarjetas queden alineadas
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(22.dp),
        )
        Text(
            group.description,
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
