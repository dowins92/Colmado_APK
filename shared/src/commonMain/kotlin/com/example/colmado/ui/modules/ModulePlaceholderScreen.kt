package com.example.colmado.ui.modules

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.theme.ColmadoColors

/** Barra superior azul marino con botón atrás y franja del color del módulo. */
@Composable
fun ModuleTopBar(title: String, accent: Color, onBack: () -> Unit) {
    // PC: el título ya está en la barra superior; aquí solo una línea discreta para volver
    if (com.example.colmado.LocalDesktopShell.current) {
        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹ Volver", color = ColmadoColors.Blue, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).clickable(onClick = onBack)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Text(title, color = Color(0xFF6B7A99), fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(accent))
        return
    }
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
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(accent))
    }
}

/** Pantalla provisional hasta que se maquete la pantalla real. */
@Composable
fun PlaceholderScreen(
    title: String,
    accent: Color,
    message: String,
    onBack: () -> Unit,
    art: @Composable (Modifier) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        ModuleTopBar(title, accent, onBack)
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            art(Modifier.fillMaxWidth().height(160.dp))
            Text(
                message,
                fontSize = 18.sp,
                color = ColmadoColors.NavyText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}
