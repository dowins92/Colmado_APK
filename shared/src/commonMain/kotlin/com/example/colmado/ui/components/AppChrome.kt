package com.example.colmado.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.theme.ColmadoColors

/** Cabecera compacta de marca para las pantallas de módulo: logo, lema y usuario. */
@Composable
fun CompactBrandHeader(userName: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth()) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            // Franja naranja que asoma por la derecha bajo la ola azul
            val orange = Path().apply {
                moveTo(0f, h * 0.94f)
                quadraticTo(w * 0.55f, h * 1.02f, w, h * 0.82f)
                lineTo(w, h * 0.6f); lineTo(0f, h * 0.6f); close()
            }
            val navy = Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h * 0.77f)
                quadraticTo(w * 0.55f, h * 0.98f, 0f, h * 0.86f)
                close()
            }
            drawRect(ColmadoColors.Background)
            drawPath(orange, ColmadoColors.Orange)
            drawPath(navy, ColmadoColors.Navy)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Awning(Modifier.width(96.dp).height(28.dp))
                Text(
                    "Colmado",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp,
                    color = Color.White,
                    modifier = Modifier.offset(y = (-4).dp),
                )
                Swoosh(Modifier.offset(y = (-8).dp).width(120.dp).height(9.dp))
            }
            Box(
                Modifier
                    .padding(horizontal = 10.dp)
                    .width(1.5.dp)
                    .height(56.dp)
                    .background(Color.White.copy(alpha = 0.6f))
            )
            Column(Modifier.weight(1f)) {
                BasicText(
                    "Tu negocio,\nen buenas manos",
                    style = TextStyle(
                        color = Color.White,
                        fontStyle = FontStyle.Italic,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 1.15.em,
                    ),
                    maxLines = 2,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 17.sp),
                    modifier = Modifier.rotate(-4f),
                )
                Swoosh(Modifier.padding(start = 28.dp, top = 2.dp).width(70.dp).height(7.dp))
            }
            UserBadge(userName)
        }
    }
}

@Composable
private fun UserBadge(userName: String) {
    // Abre el menú de usuario (Mi cuenta) si la app lo provee
    val openMenu = com.example.colmado.ui.account.LocalOpenUserMenu.current
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).then(if (openMenu != null) Modifier.clickable(onClick = openMenu) else Modifier).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(ColmadoColors.Blue),
            contentAlignment = Alignment.Center,
        ) { PersonIcon(Modifier.size(30.dp)) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Text(userName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Chevron(Modifier.size(14.dp).rotate(90f))
        }
    }
}

/** Pie con silueta de ciudad y barra de versión / cerrar sesión. */
@Composable
fun AppFooter(version: String, onAbout: () -> Unit, onLogout: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        SkylineFooter(Modifier.fillMaxWidth().height(56.dp), waves = false)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(ColmadoColors.Navy)
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAbout).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InfoIcon(Modifier.size(22.dp))
                Text("Colmado  $version", color = Color.White, fontSize = 16.sp, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(1.5.dp).height(26.dp).background(Color.White.copy(alpha = 0.6f)))
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onLogout).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PowerIcon(Modifier.size(22.dp))
                Text("Cerrar Sesión", color = Color.White, fontSize = 16.sp, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
            }
        }
    }
}
