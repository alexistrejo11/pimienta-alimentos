package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.domain.*
import kotlinx.coroutines.launch

// Captures a fixed safeguard withdrawal and requires an in-person manager signature.
@Composable
internal fun CashWithdrawalAuthorization(
    users: List<LocalUser>,
    training: Boolean,
    record: suspend (amountCentavos: Long, authorizedById: String, pin: String) -> CashWithdrawal?,
    onDismiss: () -> Unit,
    onRecorded: (CashWithdrawal) -> Unit,
) {
    val managers = users.filter { it.isManagerOrAdmin }
    var selected by remember { mutableStateOf(managers.firstOrNull()) }
    var amount by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // Blocks a second tap or keypad enter while the first withdrawal is still being saved.
    var submitting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Records the same withdrawal from either keypad enter or the visible action.
    fun submit() {
        if (submitting) return
        val cents = Money.fromInput(amount)
        val user = selected
        if (cents == null || cents <= 0) error = "Captura un importe válido."
        else if (user == null) error = "Selecciona un autorizador."
        else {
            submitting = true
            scope.launch {
                val withdrawal = record(cents, user.id, pin)
                if (withdrawal == null) {
                    error = "No se pudo autorizar la sangría."
                    submitting = false
                } else {
                    onRecorded(withdrawal)
                }
            }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            // Allows the dialog content to scroll when multiple manager profiles are present
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Registrar sangría", style = MaterialTheme.typography.titleLarge)
                Text("Motivo: Resguardo de efectivo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Importe en pesos", style = MaterialTheme.typography.labelLarge)
                Numpad(amount, { amount = it }, decimal = true, onSubmit = ::submit)
                managers.forEach { user -> PosButton(user.displayTitle(training), { selected = user }, selected = selected?.id == user.id, modifier = Modifier.fillMaxWidth()) }
                Text("PIN de Gerente o Administrador", style = MaterialTheme.typography.labelLarge)
                Numpad(pin, { pin = it }, masked = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f))
                    PosButton("Confirmar e imprimir", ::submit, enabled = !submitting, primary = true, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}



