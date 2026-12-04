package com.example.colmado.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import colmado.shared.generated.resources.Res
import colmado.shared.generated.resources.colmado_logo
import colmado.shared.generated.resources.khronos_logo
import com.example.colmado.licensing.Dates
import com.example.colmado.licensing.LicenseState
import com.example.colmado.licensing.LocalLicenseAccess
import com.example.colmado.platform.rememberDeviceCode
import com.example.colmado.ui.components.Swoosh
import com.example.colmado.ui.modules.ModuleTopBar
import com.example.colmado.ui.theme.ColmadoColors
import org.jetbrains.compose.resources.painterResource

/** Información de la app y de la desarrolladora. */
@Composable
fun AboutScreen(version: String, onBack: () -> Unit, onLoadLicense: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        ModuleTopBar("Acerca de", ColmadoColors.Orange, onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Image(
                painterResource(Res.drawable.colmado_logo),
                contentDescription = "Colmado",
                modifier = Modifier
                    .size(120.dp)
                    .shadow(10.dp, RoundedCornerShape(19))
                    .clip(RoundedCornerShape(19)),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Colmado", color = ColmadoColors.NavyText, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text("Versión ${version.removePrefix("v")}", color = ColmadoColors.Orange, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Tu negocio, en buenas manos",
                    color = ColmadoColors.NavyText,
                    fontSize = 16.sp,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Swoosh(Modifier.padding(top = 2.dp).size(120.dp, 8.dp))
            }
            InfoCard {
                CardTitle("Sobre la aplicación")
                Text(
                    "Colmado es una aplicación de gestión para pequeños negocios. " +
                        "Reúne el Área de Venta y el Almacén para controlar ventas, " +
                        "existencias y movimientos de mercancía desde el móvil.",
                    color = ColmadoColors.NavyText,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                )
            }
            LicenseInfoCard(onLoadLicense)
            InfoCard {
                CardTitle("Desarrollado por")
                Image(
                    painterResource(Res.drawable.khronos_logo),
                    contentDescription = "KHRONOS DeV — Software Development",
                    modifier = Modifier.padding(vertical = 8.dp).width(220.dp).align(Alignment.CenterHorizontally),
                )
            }
            Text(
                "© 2026 KHRONOS DeV. Todos los derechos reservados.",
                color = ColmadoColors.NavyText.copy(alpha = 0.6f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Datos de la licencia activa y acceso a la renovación. */
@Composable
private fun LicenseInfoCard(onLoadLicense: (() -> Unit)?) {
    val access = LocalLicenseAccess.current
    val license = access.license
    val deviceCode = rememberDeviceCode()
    val (statusText, statusColor) = when (val s = access.state) {
        is LicenseState.Active -> (if (s.expiringSoon) "Vence pronto" else "Vigente") to (if (s.expiringSoon) Color(0xFFE08A00) else Color(0xFF1FA34A))
        is LicenseState.Expired -> "Vencida · solo lectura" to Color(0xFFD93025)
        else -> "Sin licencia" to Color(0xFF6B7A99)
    }
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle("Licencia")
            Text(
                statusText,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 10.dp).clip(RoundedCornerShape(50)).background(statusColor)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        if (license != null) {
            LicenseRow("Negocio", license.business)
            LicenseRow("Válida hasta", Dates.format(license.expiresOn))
            LicenseRow("Módulos", license.modules.joinToString(" + ") { it.label })
            LicenseRow("N.º de serie", license.serial)
        }
        LicenseRow("Dispositivo", deviceCode)
        if (onLoadLicense != null) Text(
            "Cargar nueva licencia",
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp))
                .background(ColmadoColors.Orange).clickable(onClick = onLoadLicense).padding(vertical = 13.dp),
        )
    }
}

@Composable
private fun LicenseRow(label: String, value: String) {
    Row {
        Text(label, color = ColmadoColors.NavyText.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.width(110.dp))
        Text(value, color = ColmadoColors.NavyText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun InfoCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(4.dp, shape)
            .clip(shape)
            .background(Color.White)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun CardTitle(text: String) {
    Text(text, color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
}
