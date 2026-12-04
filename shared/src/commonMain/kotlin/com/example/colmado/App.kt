package com.example.colmado

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.example.colmado.ui.modules.ModulePlaceholderScreen
import com.example.colmado.ui.theme.ColmadoTheme
import com.example.colmado.ui.welcome.Module
import com.example.colmado.ui.welcome.WelcomeScreen

@Composable
@Preview
fun App() {
    ColmadoTheme {
        var current by rememberSaveable { mutableStateOf<Module?>(null) }
        val module = current
        if (module == null) {
            WelcomeScreen(onModuleSelected = { current = it })
        } else {
            PlatformBackHandler { current = null }
            ModulePlaceholderScreen(module, onBack = { current = null })
        }
    }
}
