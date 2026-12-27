package io.github.alexistrejo.pimienta.pos.desktop.ui.sale
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.domain.*

// Captures category, optional concept, and amount; the cashier adds the line without a manager PIN.
@Composable
internal fun OpenAmountDialog(
    categories: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (category: String, centavos: Long, concept: String) -> Unit,
    initialCategory: String? = null,
) {
    var amount by remember { mutableStateOf("") }
    var concept by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(initialCategory ?: categories.firstOrNull().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val (conceptInteraction, forceConceptKeyboard) = rememberForceSoftKeyboardInteractionSource()

    fun submit() {
        val cents = Money.fromInput(amount)
        when {
            selectedCategory.isBlank() -> error = "Selecciona una categoría."
            cents == null || cents <= 0 -> error = "Captura un importe válido."
            else -> onConfirm(selectedCategory.trim(), cents, concept)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Monto abierto", style = MaterialTheme.typography.titleLarge)
                if (initialCategory == null) {
                    Text("Categoría permitida", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        categories.forEach { category ->
                            PosButton(category, { selectedCategory = category }, selected = selectedCategory == category)
                        }
                    }
                }
                OutlinedTextField(
                    value = concept,
                    onValueChange = { concept = it.take(120) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) forceConceptKeyboard() },
                    interactionSource = conceptInteraction,
                    label = { Text("Concepto (opcional)") },
                    placeholder = { Text("Ej. 5 cucharas") },
                    singleLine = true,
                    colors = formFieldColors(),
                )
                Text("Descripción generada", style = MaterialTheme.typography.labelLarge)
                Text(
                    formatOpenAmountProductName(selectedCategory.ifBlank { "categoría" }, concept),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Importe", style = MaterialTheme.typography.labelLarge)
                Numpad(amount, { amount = it }, decimal = true, onSubmit = ::submit)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f))
                    PosButton("Agregar al carrito", ::submit, primary = true, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

