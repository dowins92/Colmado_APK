package com.example.colmado.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.AppVersion
import com.example.colmado.ui.components.AdminIcon
import com.example.colmado.ui.components.AdminIconArt
import com.example.colmado.ui.components.AlmacenGroupIcon
import com.example.colmado.ui.components.AlmacenIcon
import com.example.colmado.ui.components.AppFooter
import com.example.colmado.ui.components.Chevron
import com.example.colmado.ui.components.CompactBrandHeader
import com.example.colmado.ui.theme.ColmadoColors

/** Secciones del módulo Administración (solo administrador). */
enum class AdminSection(val title: String, val description: String, val icon: AdminIcon) {
    Users("Usuarios y permisos", "Vendedores, permisos y áreas", AdminIcon.Users),
    Staff("Personal y nómina", "Pago, faltantes, anticipos y nóminas", AdminIcon.Users),
    Sync("Sincronizar móviles", "Tienda abierta y vendedoras", AdminIcon.Sync),
    Currencies("Monedas y tasas", "Moneda base y tasas de cambio", AdminIcon.Currency),
    Taxes("Impuestos y recargos", "Recargo por transferencia", AdminIcon.Tax),
    Locations("Áreas y almacenes", "Ubicaciones de existencias", AdminIcon.Areas),
    License("Licencia", "Licencia y dispositivo", AdminIcon.License),
    Audit("Auditoría", "Quién hizo qué y cuándo", AdminIcon.Audit),
    WarehouseConfig("Config. de almacén", "Unidades, categorías y reglas", AdminIcon.WarehouseConfig),
    Backup("Copia de seguridad", "Copias, restaurar y nube", AdminIcon.Backup),
    Reset("Reiniciar la app", "Borrar todo y empezar de cero", AdminIcon.Reset),
}

@Composable
fun AdminHomeScreen(
    userName: String,
    onOpen: (AdminSection) -> Unit,
    onAbout: () -> Unit,
    onLogout: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight)) {
            CompactBrandHeader(userName)
            AdminPanel(onOpen, Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp))
            Spacer(Modifier.weight(1f).heightIn(min = 16.dp))
            AppFooter(version = AppVersion, onAbout = onAbout, onLogout = onLogout)
        }
    }
}

@Composable
private fun AdminPanel(onOpen: (AdminSection) -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.fillMaxWidth().shadow(6.dp, shape, spotColor = ColmadoColors.Navy).clip(shape)
            .background(Brush.verticalGradient(listOf(ColmadoColors.NavyDeep, ColmadoColors.Navy)))
            .border(BorderStroke(2.dp, ColmadoColors.Navy), shape)
    ) {
        Row(Modifier.fillMaxWidth().height(92.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(6.dp)) {
                AlmacenGroupIcon(AlmacenIcon.Gear, Modifier.size(40.dp))
            }
            Box(Modifier.padding(horizontal = 12.dp).width(1.5.dp).height(50.dp).background(Color.White.copy(alpha = 0.7f)))
            Column(Modifier.weight(1f)) {
                BasicText(
                    "Administración",
                    style = TextStyle(color = Color.White, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 28.sp),
                )
                Text("Solo para el administrador", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, fontStyle = FontStyle.Italic)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 3.dp, end = 3.dp, bottom = 3.dp).clip(RoundedCornerShape(20.dp))
                .background(ColmadoColors.Background).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            UsersHero { onOpen(AdminSection.Users) }
            // «Personal y nómina» solo si la licencia lo incluye
            val withStaff = com.example.colmado.licensing.LocalLicenseAccess.current.license?.modules?.contains(com.example.colmado.licensing.LicenseModule.Personal) == true
            AdminSection.entries.drop(1).filter { it != AdminSection.Staff || withStaff }.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { s -> SectionTile(s, Modifier.weight(1f)) { onOpen(s) } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun UsersHero(onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().shadow(4.dp, shape).clip(shape).background(Color.White).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AdminIconArt(AdminIcon.Users, Modifier.size(72.dp))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text("Usuarios y permisos", color = ColmadoColors.NavyText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("Crea vendedores, elige qué pueden hacer y en qué áreas trabajan.", color = Muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Chevron(Modifier.size(22.dp), color = ColmadoColors.Orange)
    }
}

@Composable
private fun SectionTile(section: AdminSection, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.shadow(3.dp, shape).clip(shape).background(Color.White).clickable(onClick = onClick)) {
        Chevron(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 6.dp).size(16.dp), color = ColmadoColors.Navy)
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AdminIconArt(section.icon, Modifier.size(52.dp))
            BasicText(
                section.title,
                style = TextStyle(color = ColmadoColors.NavyText, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp),
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(20.dp),
            )
            Text(
                section.description, color = ColmadoColors.NavyText, fontSize = 11.5.sp, lineHeight = 14.sp,
                textAlign = TextAlign.Center, minLines = 2, maxLines = 2, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}
