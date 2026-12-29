package io.github.alexistrejo.pimienta.pos.desktop.ui.catalog
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.domain.*
import java.math.BigDecimal

// Edits only the site offer (category, price, stock control); name and barcode are read-only.
@Composable
internal fun EditPosProductDialog(
    productName: String,
    categories: List<String>,
    category: String,
    barcode: String,
    initialPriceCentavos: Long,
    initialControlled: Boolean,
    sandbox: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (category: String, priceCentavos: Long, controlled: Boolean) -> Unit,
) {
    var selectedCategory by rememberSaveable { mutableStateOf(category) }
    var amount by rememberSaveable { mutableStateOf(BigDecimal.valueOf(initialPriceCentavos, 2).toPlainString()) }
    var controlled by rememberSaveable { mutableStateOf(initialControlled) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy) return
        val cents = Money.fromInput(amount)
        when {
            selectedCategory.isBlank() -> localError = "Elige una categoría de venta."
            cents == null || cents <= 0 -> localError = "Captura un precio válido."
            else -> {
                localError = null
                onSubmit(selectedCategory, cents, controlled)
            }
        }
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Editar oferta", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (sandbox) {
                        "Capacitación: el cambio queda en esta tablet y desaparece al salir o al reiniciar."
                    } else {
                        "Categoría, precio e inventario son de esta sede. Nombre y código se editan en la Web Central."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Global identity, shown for reference only.
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(productName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (barcode.isBlank()) "Sin código de barras" else "Código de barras: $barcode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("Categoría", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        PosButton(cat, { if (!busy) selectedCategory = cat }, selected = selectedCategory == cat, enabled = !busy)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = controlled, onCheckedChange = { controlled = it }, enabled = !busy)
                    Text("Controla inventario")
                }
                Text("Precio", style = MaterialTheme.typography.labelLarge)
                Numpad(amount, { if (!busy) amount = it }, decimal = true, onSubmit = ::submit, keyboardEnabled = !busy)
                (error ?: localError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f), enabled = !busy)
                    PosButton(if (busy) "Guardando…" else "Guardar", ::submit, primary = true, modifier = Modifier.weight(1f), enabled = !busy)
                }
            }
        }
    }
}

