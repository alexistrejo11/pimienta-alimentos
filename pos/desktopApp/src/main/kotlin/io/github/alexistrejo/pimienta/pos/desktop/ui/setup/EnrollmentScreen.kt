package io.github.alexistrejo.pimienta.pos.desktop.ui.setup
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

// Collects the one-time device link code; user-facing copy avoids the technical word "enrolar".
@Composable
internal fun EnrollmentScreen(
    busy: Boolean,
    error: String?,
    onEnroll: (code: String, name: String) -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("POS Desktop") }
    val canEnroll = !busy && code.length == 6 && name.trim().isNotEmpty()
    val (nameInteraction, forceNameKeyboard) = rememberForceSoftKeyboardInteractionSource()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Conectar dispositivo", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Esta caja debe vincularse al servidor de Pimienta para vender y sincronizar catálogo, turnos y ventas.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "En la Web Central genera un código de un solo uso e ingrésalo aquí. Elige un nombre claro para esta caja (por ejemplo Caja 1 o Patio).",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Código de conexión", style = MaterialTheme.typography.labelLarge)
            // Same on-screen digits as Mobile, plus the physical keyboard; the HID scanner is stopped while this form is visible.
            Numpad(
                value = code,
                changed = { incoming -> code = incoming.filter(Char::isDigit).take(6) },
                masked = true,
                revealValue = true,
                keyboardEnabled = !busy,
                onSubmit = { if (canEnroll) onEnroll(code, name.trim()) },
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) forceNameKeyboard() },
                interactionSource = nameInteraction,
                label = { Text("Nombre del dispositivo") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    keyboardType = KeyboardType.Text,
                ),
                colors = formFieldColors(),
            )
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            PosButton(
                label = if (busy) "Conectando…" else "Conectar dispositivo",
                click = { onEnroll(code, name.trim()) },
                enabled = canEnroll,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
