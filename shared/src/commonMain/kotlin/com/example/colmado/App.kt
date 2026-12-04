package com.example.colmado

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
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
import com.example.colmado.ui.components.PosIllustration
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
    data class Group(val group: AlmacenGroup) : Screen { override val route = "group/${group.name}" }
    data class Feature(val group: AlmacenGroup, val feature: AlmacenFeature) : Screen {
        override val route = "feature/${group.name}/${feature.name}"
    }

    companion object {
        fun fromRoute(route: String): Screen {
            val parts = route.split("/")
            return when (parts[0]) {
                "venta" -> Venta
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
        var showSplash by rememberSaveable { mutableStateOf(true) }
        Crossfade(showSplash, animationSpec = tween(450)) { splash ->
            if (splash) SplashScreen(version = AppVersion, onFinished = { showSplash = false })
            else AppNavigation()
        }
    }
}

const val AppVersion = "v1.0"

@Composable
private fun AppNavigation() {
    var stack by rememberSaveable(stateSaver = BackStackSaver) { mutableStateOf(listOf<Screen>(Screen.Welcome)) }
    fun push(screen: Screen) { stack = stack + screen }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun resetTo(screen: Screen) { stack = listOf(screen) }

    PlatformBackHandler(enabled = stack.size > 1) { pop() }

    when (val screen = stack.last()) {
        Screen.Welcome -> WelcomeScreen(onModuleSelected = {
            push(if (it == Module.Venta) Screen.Venta else Screen.Almacen)
        })
        Screen.Venta -> PlaceholderScreen(
            title = Module.Venta.title,
            accent = ColmadoColors.Blue,
            message = "Pendiente de maquetar el módulo Área de Venta.",
            onBack = ::pop,
        ) { PosIllustration(it) }
        Screen.Almacen -> AlmacenHomeScreen(
            userName = "Admin",
            onOpenVenta = { push(Screen.Venta) },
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
