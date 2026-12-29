package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PinCheck
import kotlinx.coroutines.launch

// What the manager is about to sign, shown above the PIN so the form can stay behind.
internal data class AuthorizationSummary(val headline: String, val detail: String)

// Confirms a Manager PIN for high-impact actions such as sealing a shift.
// Flows that capture data first open this dialog as their last step.
@Composable
internal fun ManagerPinDialog(
    users: List<LocalUser>,
    title: String,
    initialManager: LocalUser? = null,
    verifyPin: PinCheck? = null,
    training: Boolean = false,
    summary: AuthorizationSummary? = null,
    confirmLabel: String? = null,
    dismissLabel: String = "Cancelar",
    emptyManagersMessage: String = "No hay usuarios Gerente o Administrador activos.",
    // Runs an action that checks the PIN itself; returns an error to show, or null on success.
    execute: (suspend (LocalUser, String) -> String?)? = null,
    onDismiss: () -> Unit,
    onApproved: (LocalUser, String) -> Unit = { _, _ -> },
) {
    val isTraining = training
    val managers = remember(users) {
        users.filter { it.active && it.isManagerOrAdmin }
    }
    var selectedId by rememberSaveable { mutableStateOf((initialManager ?: managers.firstOrNull())?.id) }
    val selected = remember(selectedId, managers) { managers.firstOrNull { it.id == selectedId } ?: initialManager ?: managers.firstOrNull() }
    var pin by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    // Not saveable: the running coroutine dies with this composition.
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun submit() {
        // Blocks a second tap while the first attempt is still running.
        if (busy) return
        val authorizer = selected
        if (authorizer == null) {
            error = "Selecciona un perfil de Gerente o Administrador."
            return
        }
        if (pin.length < 4) {
            error = "Captura los cuatro dígitos del PIN."
            return
        }
        val enteredPin = pin
        if (execute != null) {
            busy = true
            error = null
            scope.launch {
                val failure = execute(authorizer, enteredPin)
                busy = false
                if (failure != null) {
                    error = failure
                    pin = ""
                }
            }
        } else if (verifyPin != null) {
            busy = true
            scope.launch {
                val valid = verifyPin.verify(authorizer.id, enteredPin)
                busy = false
                if (valid) {
                    onApproved(authorizer, enteredPin)
                } else {
                    error = "PIN de ${authorizer.displayName} incorrecto."
                    pin = ""
                }
            }
        } else {
            onApproved(authorizer, enteredPin)
        }
    }

    Dialog(onDismissRequest = { /* Prevent accidental dismiss on backdrop tap for security */ }) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(if (summary != null) 10.dp else 12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                // Only the body scrolls, so the actions stay reachable on short screens.
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(if (summary != null) 10.dp else 12.dp)
                ) {
                    if (summary != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(summary.headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    summary.detail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Text("Selecciona el autorizador (Gerente o Administrador):", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (managers.isEmpty()) {
                        Text(emptyManagersMessage, color = MaterialTheme.colorScheme.error)
                    } else {
                        ProfilePicker(
                            profiles = managers,
                            selectedId = selected?.id,
                            training = isTraining,
                            onSelect = { if (!busy) { selectedId = it.id; error = null } },
                        )
                    }
                    Text("PIN de ${selected?.displayName ?: "Gerente o Administrador"}", style = MaterialTheme.typography.labelLarge)
                    Numpad(pin, { if (!busy) { pin = it; error = null } }, masked = true, keyHeight = if (summary != null) 36.dp else 38.dp, keyboardEnabled = !busy, onKeyboardSubmit = ::submit)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton(dismissLabel, onDismiss, enabled = !busy, modifier = Modifier.weight(1f))
                    PosButton(
                        label = if (busy) "Verificando…" else confirmLabel ?: if (title.contains("Autorizar", ignoreCase = true)) "Autorizar" else "Firmar",
                        click = ::submit,
                        enabled = !busy && pin.length >= 4 && selected != null,
                        primary = true,
                        modifier = Modifier.weight(if (confirmLabel != null) 1.5f else 1f),
                    )
                }
            }
        }
    }
}
