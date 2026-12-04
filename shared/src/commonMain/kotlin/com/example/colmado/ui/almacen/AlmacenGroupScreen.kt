package com.example.colmado.ui.almacen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.components.AlmacenGroupIcon
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.modules.ModuleTopBar
import com.example.colmado.ui.theme.ColmadoColors

/** Lista de submódulos de una agrupación de Almacén. */
@Composable
fun AlmacenGroupScreen(
    group: AlmacenGroup,
    onBack: () -> Unit,
    onOpenFeature: (AlmacenFeature) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        ModuleTopBar("Almacén · ${group.title}", ColmadoColors.Orange, onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            group.features.forEach { feature ->
                FeatureCard(feature) { onOpenFeature(feature) }
            }
        }
    }
}

@Composable
private fun FeatureCard(feature: AlmacenFeature, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(4.dp, shape)
            .clip(shape)
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(ColmadoColors.Orange.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { AlmacenGroupIcon(feature.icon, Modifier.size(42.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(feature.title, color = ColmadoColors.NavyText, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                feature.bullets.joinToString("  ·  "),
                color = ColmadoColors.NavyText.copy(alpha = 0.75f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(ColmadoColors.Orange),
            contentAlignment = Alignment.Center,
        ) { Chevron(Modifier.size(20.dp)) }
    }
}
