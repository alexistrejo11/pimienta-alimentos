package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PinCheck
import kotlinx.coroutines.launch
// Confirms a Manager PIN for high-impact actions such as sealing a shift.
@Composable
internal fun ManagerPinDialog(
    users: List<LocalUser>,
    title: String,
    initialManager: LocalUser? = null,
    verifyPin: PinCheck? = null,
    training: Boolean = false,
    onDismiss: () -> Unit,
    onApproved: (LocalUser, String) -> Unit
) {
    val isTraining = training
    val managers = remember(users) {
        users.filter { it.active && it.isManagerOrAdmin }
    }
    var selectedId by rememberSaveable { mutableStateOf((initialManager ?: managers.firstOrNull())?.id) }
    val selected = remember(selectedId, managers) { managers.firstOrNull { it.id == selectedId } ?: initialManager ?: managers.firstOrNull() }
    var pin by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun submit() {
        val authorizer = selected
        if (authorizer == null) {
            error = "Selecciona un perfil de Gerente o Administrador."
            return
        }
        if (pin.length < 4) {
            error = "Captura los cuatro dígitos del PIN."
            return
        }
        if (verifyPin != null) {
            scope.launch {
                busy = true
                val valid = verifyPin.verify(authorizer.id, pin)
                busy = false
                if (valid) {
                    onApproved(authorizer, pin)
                } else {
                    error = "PIN de ${authorizer.displayName} incorrecto."
                    pin = ""
                }
            }
        } else {
            onApproved(authorizer, pin)
        }
    }

    Dialog(onDismissRequest = { /* Prevent accidental dismiss on backdrop tap for security */ }) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text("Selecciona el autorizador (Gerente o Administrador):", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (managers.isEmpty()) {
                    Text("No hay usuarios Gerente o Administrador activos.", color = MaterialTheme.colorScheme.error)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        managers.forEach { user ->
                            PosButton(
                                label = user.displayTitle(isTraining),
                                click = { selectedId = user.id; error = null },
                                selected = selected?.id == user.id,
                            )
                        }
                    }
                }
                Text("PIN de ${selected?.displayName ?: "Gerente o Administrador"}", style = MaterialTheme.typography.labelLarge)
                Numpad(pin, { pin = it }, masked = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, enabled = !busy, modifier = Modifier.weight(1f))
                    PosButton(
                        label = if (busy) "Verificando…" else if (title.contains("Autorizar", ignoreCase = true)) "Autorizar" else "Firmar",
                        click = ::submit,
                        enabled = !busy && pin.length >= 4 && selected != null,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

