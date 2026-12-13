package com.example.colmado.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.colmado.ui.modules.ModuleTopBar
import com.example.colmado.ui.theme.ColmadoColors

internal val Danger = Color(0xFFD93025)
internal val Success = Color(0xFF1FA34A)
internal val Muted = Color(0xFF6B7A99)

/** Estructura común de las pantallas de Administración: barra con "atrás" y contenido con scroll. */
@Composable
internal fun AdminScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(ColmadoColors.Background)) {
        ModuleTopBar(title, ColmadoColors.Navy, onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun AdminCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.fillMaxWidth().shadow(3.dp, shape).clip(shape).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun SectionTitle(text: String, subtitle: String? = null) {
    Column {
        Text(text, color = ColmadoColors.NavyText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        subtitle?.let { Text(it, color = Muted, fontSize = 13.sp) }
    }
}

@Composable
internal fun ActionButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = ColmadoColors.Orange,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(12.dp))
            .background(if (enabled) color else color.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun TextLink(text: String, color: Color = ColmadoColors.Blue, onClick: () -> Unit) {
    Text(
        text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
internal fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    capitalize: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        // Los buscadores se limpian de un toque
        trailingIcon = if (label.startsWith("Buscar") && value.isNotEmpty()) ({ ClearButton { onChange("") } }) else null,
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            capitalization = if (capitalize) KeyboardCapitalization.Words else KeyboardCapitalization.None,
        ),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
            focusedBorderColor = ColmadoColors.Blue, unfocusedBorderColor = Color(0xFFD5DFEF),
        ),
        modifier = modifier,
    )
}

/** Botón «✕» para vaciar un buscador. */
@Composable
internal fun ClearButton(onClear: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(CircleShape).background(Color(0xFFEEF1F6)).clickable(onClick = onClear),
        contentAlignment = Alignment.Center,
    ) { Text("✕", color = Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

/** Mensaje de resultado (verde) o error (rojo). */
@Composable
internal fun Notice(text: String?, isError: Boolean) {
    if (text == null) return
    val color = if (isError) Danger else Success
    Text(
        text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.1f)).padding(10.dp),
    )
}
