package com.example.colmado.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import colmado.shared.generated.resources.Res
import colmado.shared.generated.resources.colmado_logo
import colmado.shared.generated.resources.khronos_emblem
import com.example.colmado.ui.components.SkylineFooter
import com.example.colmado.ui.components.Swoosh
import com.example.colmado.ui.theme.ColmadoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/** Duración de la carga simulada; cuando exista la inicialización real (SQLite) se enlazará aquí. */
private const val LoadingMillis = 2400

@Composable
fun SplashScreen(version: String, onFinished: () -> Unit) {
    val finish by rememberUpdatedState(onFinished)
    val logoScale = remember { Animatable(0.82f) }
    val logoAlpha = remember { Animatable(0f) }
    val contentAlpha = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { logoAlpha.animateTo(1f, tween(500)) }
        launch { logoScale.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
        delay(300)
        launch { contentAlpha.animateTo(1f, tween(500)) }
        progress.animateTo(1f, tween(LoadingMillis, easing = FastOutSlowInEasing))
        delay(250)
        finish()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFF1748A8), ColmadoColors.Navy, ColmadoColors.NavyDeep),
                    radius = 1400f,
                )
            )
    ) {
        // Silueta de la ciudad muy tenue al fondo
        SkylineFooter(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(190.dp)
                .alpha(0.35f),
            waves = false,
        )
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Image(
                painterResource(Res.drawable.colmado_logo),
                contentDescription = "Colmado",
                modifier = Modifier
                    .size(200.dp)
                    .scale(logoScale.value)
                    .alpha(logoAlpha.value)
                    .shadow(18.dp, RoundedCornerShape(19), spotColor = Color.Black)
                    .clip(RoundedCornerShape(19)),
            )
            Column(
                Modifier.alpha(contentAlpha.value),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Tu negocio, en buenas manos",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 18.dp),
                )
                Swoosh(Modifier.padding(top = 4.dp).width(150.dp).height(10.dp))
                Spacer(Modifier.height(48.dp))
                LoadingBar(progress.value, Modifier.widthIn(max = 320.dp).fillMaxWidth())
                Row(
                    Modifier.widthIn(max = 320.dp).fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(loadingMessage(progress.value), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    Text("${(progress.value * 100).toInt()}%", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.weight(1.2f))
            Column(
                Modifier.alpha(contentAlpha.value).padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Desarrollado por", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                KhronosSignature(Modifier.padding(top = 8.dp))
                Text(version, color = ColmadoColors.OrangeLight, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** Firma de la desarrolladora: emblema de KHRONOS DeV junto a su nombre. */
@Composable
private fun KhronosSignature(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painterResource(Res.drawable.khronos_emblem),
            contentDescription = "KHRONOS DeV",
            modifier = Modifier.height(46.dp),
        )
        Column(Modifier.padding(start = 10.dp)) {
            Text(
                "KHRONOS DeV",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp,
            )
            Text(
                "SOFTWARE DEVELOPMENT",
                color = Color(0xFF9FC3F5),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.6.sp,
            )
        }
    }
}

private fun loadingMessage(p: Float) = when {
    p < 0.35f -> "Iniciando…"
    p < 0.7f -> "Preparando módulos…"
    p < 1f -> "Cargando inventario…"
    else -> "¡Listo!"
}

/** Barra de progreso redondeada con brillo que recorre el tramo cargado. */
@Composable
private fun LoadingBar(progress: Float, modifier: Modifier = Modifier) {
    val shimmer by rememberInfiniteTransition().animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
    )
    Canvas(modifier.height(10.dp)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = r)
        val w = size.width * progress
        if (w <= 0f) return@Canvas
        drawRoundRect(
            Brush.horizontalGradient(listOf(ColmadoColors.OrangeDark, ColmadoColors.OrangeLight), endX = w),
            size = Size(w, size.height),
            cornerRadius = r,
        )
        val cx = size.width * shimmer
        if (cx < w) {
            val half = size.width * 0.12f
            drawRoundRect(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                    startX = cx - half,
                    endX = cx + half,
                ),
                topLeft = Offset((cx - half).coerceAtLeast(0f), 0f),
                size = Size((minOf(cx + half, w) - (cx - half).coerceAtLeast(0f)).coerceAtLeast(0f), size.height),
                cornerRadius = r,
            )
        }
    }
}
