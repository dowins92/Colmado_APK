package com.example.colmado.ui.login

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.theme.ColmadoColors

private enum class SetupStep { Name, Pin, Confirm }

/**
 * Primera configuración tras activar la licencia: el administrador elige su nombre y su PIN.
 * Nunca hay una clave por defecto.
 * @param onCreate crea el administrador; devuelve un mensaje de error o null si todo fue bien.
 */
@Composable
fun AdminSetupScreen(businessName: String?, onCreate: (name: String, pin: String) -> String?) {
    var step by rememberSaveable { mutableStateOf(SetupStep.Name) }
    var name by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var errorKey by remember { mutableIntStateOf(0) }

    BoxWithConstraints(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandBanner("Configura el administrador", businessName ?: "Primer inicio de Colmado")
            StepIndicator(step)
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
                    .shadow(5.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(Color.White).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (step) {
                    SetupStep.Name -> {
                        Title("¿Cómo te llamas?", "Serás el administrador: tendrás acceso a todo el sistema y podrás crear vendedores.")
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(40); error = null },
                            label = { Text("Nombre del administrador") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { if (name.isNotBlank()) step = SetupStep.Pin }),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = ColmadoColors.Blue, unfocusedBorderColor = Color(0xFFD5DFEF)),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button("Continuar", enabled = name.isNotBlank()) { step = SetupStep.Pin }
                    }
                    SetupStep.Pin, SetupStep.Confirm -> {
                        val confirming = step == SetupStep.Confirm
                        val value = if (confirming) confirm else pin
                        Title(
                            if (confirming) "Repite tu PIN" else "Elige tu PIN",
                            if (confirming) "Teclea de nuevo el mismo PIN para confirmarlo." else "Entre 4 y 6 cifras. Lo usarás para entrar en Colmado.",
                        )
                        PinDots(value.length, 6, errorKey)
                        // Espacio reservado siempre: el teclado no se mueve al aparecer o desaparecer el error
                        Text(error ?: " ", color = Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, minLines = 2)
                        PinPad(
                            onDigit = { d ->
                                error = null
                                if (confirming) { if (confirm.length < 6) confirm += d } else { if (pin.length < 6) pin += d }
                            },
                            onDelete = { if (confirming) confirm = confirm.dropLast(1) else pin = pin.dropLast(1) },
                            confirmEnabled = value.length >= 4,
                            onConfirm = {
                                if (!confirming) {
                                    step = SetupStep.Confirm
                                } else if (confirm != pin) {
                                    error = "Los PIN no coinciden. Vuelve a elegirlo."
                                    errorKey++
                                    pin = ""; confirm = ""
                                    step = SetupStep.Pin
                                } else {
                                    error = onCreate(name.trim(), pin)
                                    if (error != null) errorKey++
                                }
                            },
                        )
                        Text(
                            "Atrás",
                            color = ColmadoColors.Blue,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                error = null
                                if (confirming) { confirm = ""; step = SetupStep.Pin } else { pin = ""; step = SetupStep.Name }
                            }.padding(10.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StepIndicator(step: SetupStep) {
    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("Nombre", "PIN", "Confirmar").forEachIndexed { i, label ->
            val active = i <= step.ordinal
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(if (active) ColmadoColors.Orange else Color(0xFFD5DFEF)),
                contentAlignment = Alignment.Center,
            ) { Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            Text(label, color = if (active) ColmadoColors.NavyText else Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp, end = 14.dp))
        }
    }
}

@Composable
private fun Title(title: String, subtitle: String) {
    Text(title, color = ColmadoColors.NavyText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
    Text(subtitle, color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
}

@Composable
private fun Button(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
            .background(if (enabled) ColmadoColors.Orange else Color(0xFFF3C9A3))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
}
