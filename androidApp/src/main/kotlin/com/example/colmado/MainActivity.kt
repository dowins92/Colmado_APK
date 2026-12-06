package com.example.colmado

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.colmado.sync.ShopGuestService

// FragmentActivity: la requiere el diálogo de huella (BiometricPrompt)
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Cabecera y pie en azul marino: iconos del sistema en blanco
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Móvil de la vendedora: si estaba enlazado a la tienda de la jornada, se reconecta solo
        ShopGuestService.resumeIfActive(this)
        com.example.colmado.sync.ShopHostService.resumeIfWasOpen(this)

        setContent {
            App()
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
