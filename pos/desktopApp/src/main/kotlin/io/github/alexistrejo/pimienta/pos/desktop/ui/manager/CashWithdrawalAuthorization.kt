package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.domain.*

// Captures a fixed safeguard withdrawal, then asks for an in-person manager signature in a separate step.
@Composable
internal fun CashWithdrawalAuthorization(
    users: List<LocalUser>,
    training: Boolean,
    record: suspend (amountCentavos: Long, authorizedById: String, pin: String) -> CashWithdrawal?,
    onDismiss: () -> Unit,
    onRecorded: (CashWithdrawal) -> Unit,
) {
    var amount by remember { mutableStateOf("") }
    var authorizing by remember { mutableStateOf(false) }
    val cents = Money.fromInput(amount)?.takeIf { it > 0 }

    fun next() {
        if (cents != null) authorizing = true
    }

    // Step 2: the manager signs. Going back keeps the captured amount.
    if (authorizing && cents != null) {
        ManagerPinDialog(
            users = users,
            title = "Autorizar sangría",
            training = training,
            summary = AuthorizationSummary("Sangría de ${Money.format(cents)}", "Motivo: Resguardo de efectivo"),
            confirmLabel = "Confirmar e imprimir",
            dismissLabel = "Volver",
            execute = { manager, pin ->
                val withdrawal = record(cents, manager.id, pin)
                if (withdrawal == null) {
                    "No se pudo autorizar la sangría."
                } else {
                    onRecorded(withdrawal)
                    null
                }
            },
            onDismiss = { authorizing = false },
        )
        return
    }

    // Step 1: amount only.
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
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
                Numpad(amount, { amount = it }, decimal = true, onSubmit = ::next)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f))
                    PosButton("Continuar", ::next, enabled = cents != null, primary = true, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
