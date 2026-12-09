package com.example.colmado.ui.welcome

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.components.Awning
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.PosIllustration
import com.example.colmado.ui.components.SkylineFooter
import com.example.colmado.ui.components.SpeedCart
import com.example.colmado.ui.components.Swoosh
import com.example.colmado.ui.components.WarehouseIllustration
import com.example.colmado.ui.theme.ColmadoColors

/** Módulos principales de la aplicación. */
enum class Module(val title: String) {
    Venta("Área de Venta"),
    Almacen("Almacén"),
    Administracion("Administración"),
    /** v1.1: Área de Elaboración (si la licencia la incluye). */
    Elaboracion("Elaboración"),
}

/** @param showAdmin el módulo Administración solo lo ve el administrador. */
@Composable
fun WelcomeScreen(onModuleSelected: (Module) -> Unit, showAdmin: Boolean = false, showElaboracion: Boolean = false) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ColmadoColors.Background, ColmadoColors.BackgroundBottom)))
    ) {
        // Ocupa justo la pantalla: si no cabe, todo se reduce en proporción (el pie siempre queda abajo)
        com.example.colmado.ui.components.FitToScreen(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandHeader()
            Spacer(Modifier.height(20.dp))
            Text(
                "¡Bienvenido!",
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ColmadoColors.NavyText,
            )
            Text(
                "Selecciona el módulo que deseas utilizar",
                fontSize = 17.sp,
                color = ColmadoColors.NavyText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(24.dp))
            Row(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ModuleCard(
                    title = "Área de\nVenta",
                    accent = ColmadoColors.Blue,
                    gradient = listOf(ColmadoColors.BlueLight, ColmadoColors.Blue),
                    modifier = Modifier.weight(1f),
                    onClick = { onModuleSelected(Module.Venta) },
                ) { PosIllustration(it) }
                ModuleCard(
                    title = "Almacén",
                    accent = ColmadoColors.Orange,
                    gradient = listOf(ColmadoColors.OrangeLight, ColmadoColors.Orange),
                    modifier = Modifier.weight(1f),
                    onClick = { onModuleSelected(Module.Almacen) },
                ) { WarehouseIllustration(it) }
            }
            if (showElaboracion) {
                ElaboracionModuleCard(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp),
                    onClick = { onModuleSelected(Module.Elaboracion) },
                )
            }
            if (showAdmin) {
                AdminModuleCard(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp),
                    onClick = { onModuleSelected(Module.Administracion) },
                )
            }
            Spacer(Modifier.height(32.dp))
            Text(
                "Gestiona tu negocio\nde forma fácil y eficiente",
                fontFamily = FontFamily.Cursive,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                color = ColmadoColors.NavyText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 28.dp).rotate(-4f),
            )
            Swoosh(Modifier.padding(top = 4.dp).width(150.dp).height(10.dp))
            Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
            SkylineFooter(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            )
            Box(Modifier.fillMaxWidth().background(ColmadoColors.Navy).navigationBarsPadding())
        }
        }
    }
}

@Composable
private fun BrandHeader() {
    Box(Modifier.fillMaxWidth()) {
        // Fondo azul marino con borde inferior curvo y banda azul clara
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val band = Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.80f)
                cubicTo(w * 0.7f, h * 1.0f, w * 0.3f, h * 1.0f, 0f, h * 0.88f)
                close()
            }
            drawPath(band, ColmadoColors.BlueSoft.copy(alpha = 0.55f))
            val main = Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.80f)
                cubicTo(w * 0.68f, h * 0.97f, w * 0.3f, h * 0.95f, 0f, h * 0.74f)
                close()
            }
            drawPath(
                main,
                Brush.radialGradient(
                    listOf(ColmadoColors.Navy, ColmadoColors.NavyDeep),
                    center = Offset(w * 0.5f, h * 0.35f),
                    radius = w * 0.8f,
                ),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 20.dp, bottom = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Awning(Modifier.width(200.dp).height(58.dp))
            Box(Modifier.offset(y = (-6).dp)) {
                Text(
                    "Colmado",
                    fontSize = 58.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-1).sp,
                    color = Color.White,
                    modifier = Modifier.padding(end = 44.dp),
                )
                SpeedCart(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 26.dp, y = 2.dp)
                        .size(width = 64.dp, height = 44.dp)
                )
            }
            Swoosh(Modifier.offset(y = (-10).dp).width(240.dp).height(18.dp))
            Text(
                "Tu negocio, en buenas manos",
                fontSize = 19.sp,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                modifier = Modifier.rotate(-3f),
            )
        }
    }
}

@Composable
private fun ModuleCard(
    title: String,
    accent: Color,
    gradient: List<Color>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    illustration: @Composable (Modifier) -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .shadow(10.dp, shape, ambientColor = accent, spotColor = accent)
            .clip(shape)
            .background(Color.White)
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(gradient)),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.matchParentSize()) {
                drawCircle(
                    Color.White.copy(alpha = 0.14f),
                    radius = size.minDimension * 0.62f,
                    center = Offset(size.width * 0.5f, size.height * 0.95f),
                )
            }
            illustration(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 12.dp))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(92.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Se reduce el tamaño en pantallas estrechas para no partir palabras
            BasicText(
                title,
                style = TextStyle(
                    fontWeight = FontWeight.ExtraBold,
                    color = ColmadoColors.NavyText,
                    lineHeight = 1.15.em,
                ),
                maxLines = title.lines().size,
                autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 21.sp),
                modifier = Modifier.weight(1f).padding(end = 6.dp),
            )
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center,
            ) {
                Chevron(Modifier.size(22.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(accent))
    }
}

/** Tarjeta ancha del módulo Administración (solo administrador), en el azul marino de la marca. */
@Composable
private fun AdminModuleCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .shadow(10.dp, shape, ambientColor = ColmadoColors.Navy, spotColor = ColmadoColors.Navy)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(ColmadoColors.Navy, Color(0xFF1748A8))))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White).padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) { com.example.colmado.ui.components.AdminIllustration(Modifier.height(48.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            BasicText(
                "Administración",
                style = TextStyle(color = Color.White, fontWeight = FontWeight.ExtraBold),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 21.sp),
            )
            Text("Usuarios, monedas y configuración", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        }
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(ColmadoColors.Orange),
            contentAlignment = Alignment.Center,
        ) { Chevron(Modifier.size(22.dp)) }
    }
}

/** Tarjeta del módulo Elaboración (verde): fichas de costo y producción. */
@Composable
private fun ElaboracionModuleCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val green = com.example.colmado.ui.elaboracion.ElabGreen
    Row(
        modifier
            .shadow(10.dp, shape, ambientColor = green, spotColor = green)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(green, Color(0xFF4CC47F))))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) { com.example.colmado.ui.elaboracion.ElaboracionIllustration(Modifier.size(52.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text("Elaboración", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp)
            Text("Fichas de costo y producción", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
        }
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(ColmadoColors.Orange),
            contentAlignment = Alignment.Center,
        ) { Chevron(Modifier.size(22.dp)) }
    }
}
