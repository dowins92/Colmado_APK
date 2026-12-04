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
import com.example.colmado.ui.components.PosIllustration
import com.example.colmado.ui.components.WarehouseIllustration
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.welcome.Module

/** Pantalla provisional de cada módulo hasta que se construyan sus submódulos. */
@Composable
fun ModulePlaceholderScreen(module: Module, onBack: () -> Unit) {
    val accent = if (module == Module.Venta) ColmadoColors.Blue else ColmadoColors.Orange
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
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
            Text(module.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(accent))
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val art = Modifier.fillMaxWidth().height(160.dp)
            if (module == Module.Venta) PosIllustration(art) else WarehouseIllustration(art)
            Text(
                "Los submódulos de ${module.title} se irán añadiendo aquí.",
                fontSize = 18.sp,
                color = ColmadoColors.NavyText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}
