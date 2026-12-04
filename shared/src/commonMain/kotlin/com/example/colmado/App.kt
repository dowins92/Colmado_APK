package com.example.colmado

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.example.colmado.ui.activation.ActivationScreen
import com.example.colmado.ui.activation.ActivationStatus
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.example.colmado.ui.almacen.AlmacenFeature
import com.example.colmado.ui.almacen.AlmacenGroup
import com.example.colmado.ui.almacen.AlmacenGroupScreen
import com.example.colmado.ui.almacen.AlmacenHomeScreen
import com.example.colmado.ui.components.AlmacenGroupIcon
import com.example.colmado.ui.components.VentasIconArt
import com.example.colmado.ui.ventas.VentasFeature
import com.example.colmado.ui.ventas.VentasHomeScreen
import com.example.colmado.ui.ventas.mostrador.MostradorScreen
import com.example.colmado.ui.about.AboutScreen
import com.example.colmado.ui.modules.PlaceholderScreen
import com.example.colmado.ui.splash.SplashScreen
import com.example.colmado.ui.theme.ColmadoColors
import com.example.colmado.ui.theme.ColmadoTheme
import com.example.colmado.ui.welcome.Module
import com.example.colmado.ui.welcome.WelcomeScreen

/** Pantallas de la app. Cada una se serializa como ruta de texto para sobrevivir a la rotación. */
sealed interface Screen {
    val route: String

    data object Welcome : Screen { override val route = "welcome" }
    data object Venta : Screen { override val route = "venta" }
    data object Almacen : Screen { override val route = "almacen" }
    data object About : Screen { override val route = "about" }
    data class VentaFeature(val feature: VentasFeature) : Screen { override val route = "venta/${feature.name}" }
    data class Group(val group: AlmacenGroup) : Screen { override val route = "group/${group.name}" }
    data class Feature(val group: AlmacenGroup, val feature: AlmacenFeature) : Screen {
        override val route = "feature/${group.name}/${feature.name}"
    }

    companion object {
        fun fromRoute(route: String): Screen {
            val parts = route.split("/")
            return when (parts[0]) {
                "venta" -> if (parts.size > 1) VentaFeature(VentasFeature.valueOf(parts[1])) else Venta
                "almacen" -> Almacen
                "about" -> About
                "group" -> Group(AlmacenGroup.valueOf(parts[1]))
                "feature" -> Feature(AlmacenGroup.valueOf(parts[1]), AlmacenFeature.valueOf(parts[2]))
                else -> Welcome
            }
        }
    }
}

private val BackStackSaver = listSaver<List<Screen>, String>(
    save = { stack -> stack.map { it.route } },
    restore = { routes -> routes.map(Screen::fromRoute) },
)

@Composable
@Preview
fun App() {
    ColmadoTheme {
        // Splash → activación (mientras no haya licencia válida) → app
        var stage by rememberSaveable { mutableStateOf(AppStage.Splash) }
        Crossfade(stage, animationSpec = tween(450)) { current ->
            when (current) {
                AppStage.Splash -> SplashScreen(version = AppVersion, onFinished = { stage = AppStage.Activation })
                AppStage.Activation -> ActivationFlow(onActivated = { stage = AppStage.Main })
                AppStage.Main -> AppNavigation()
            }
        }
    }
}

private enum class AppStage { Splash, Activation, Main }

@Composable
private fun ActivationFlow(onActivated: () -> Unit) {
    var status by remember { mutableStateOf<ActivationStatus>(ActivationStatus.Idle) }
    var pending by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pending) {
        if (pending == null) return@LaunchedEffect
        status = ActivationStatus.Checking
        delay(700)
        // TODO(licencias, paso 3): verificar firma ECDSA, código de dispositivo y expiración, y guardar la activación
        status = ActivationStatus.Failed("Licencia recibida. La verificación se activará en el siguiente paso del desarrollo.")
        pending = null
    }
    ActivationScreen(
        status = status,
        onLicense = { pending = it },
        onSkip = onActivated, // temporal: acceso de desarrollo hasta que exista la verificación
    )
}

const val AppVersion = "v1.0"

@Composable
private fun AppNavigation() {
    var stack by rememberSaveable(stateSaver = BackStackSaver) { mutableStateOf(listOf<Screen>(Screen.Welcome)) }
    fun push(screen: Screen) { stack = stack + screen }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun resetTo(screen: Screen) { stack = listOf(screen) }
    // Saltar entre Venta y Almacén sin apilar pantallas: siempre "Bienvenida → módulo"
    fun switchModule(screen: Screen) { stack = listOf(Screen.Welcome, screen) }

    PlatformBackHandler(enabled = stack.size > 1) { pop() }

    when (val screen = stack.last()) {
        Screen.Welcome -> WelcomeScreen(onModuleSelected = {
            push(if (it == Module.Venta) Screen.Venta else Screen.Almacen)
        })
        Screen.Venta -> VentasHomeScreen(
            userName = "Admin",
            onOpenFeature = { push(Screen.VentaFeature(it)) },
            onOpenAlmacen = { switchModule(Screen.Almacen) },
            onAbout = { push(Screen.About) },
            onLogout = { resetTo(Screen.Welcome) },
        )
        is Screen.VentaFeature -> when (screen.feature) {
            VentasFeature.Mostrador -> MostradorScreen(onBack = ::pop)
            else -> PlaceholderScreen(
                title = screen.feature.title,
                accent = ColmadoColors.Blue,
                message = "Pendiente de maquetar: ${screen.feature.title}.",
                onBack = ::pop,
            ) { VentasIconArt(screen.feature.icon, it) }
        }
        Screen.Almacen -> AlmacenHomeScreen(
            userName = "Admin",
            onOpenVenta = { switchModule(Screen.Venta) },
            onOpenGroup = { push(Screen.Group(it)) },
            onAbout = { push(Screen.About) },
            onLogout = { resetTo(Screen.Welcome) },
        )
        Screen.About -> AboutScreen(version = AppVersion, onBack = ::pop)
        is Screen.Group -> AlmacenGroupScreen(
            group = screen.group,
            onBack = ::pop,
            onOpenFeature = { push(Screen.Feature(screen.group, it)) },
        )
        is Screen.Feature -> PlaceholderScreen(
            title = screen.feature.title,
            accent = ColmadoColors.Orange,
            message = "Pendiente de maquetar: ${screen.feature.title}.",
            onBack = ::pop,
        ) { AlmacenGroupIcon(screen.feature.icon, it) }
    }
}
