package io.github.alexistrejo.pimienta.pos.desktop.ui.catalog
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

// Captures price for an unknown barcode without creating a catalog product by default.
@Composable
internal fun PendingCatalogDialog(
    barcode: String,
    openAmountAvailable: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    onSaveToCatalog: () -> Unit = {},
    onOpenAmount: () -> Unit = {},
) {
    var amount by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val cents = Money.fromInput(amount)
        if (cents == null || cents <= 0) {
            error = "Captura un importe válido."
            return
        }
        onConfirm(cents)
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
                Text("Código no está en el catálogo", style = MaterialTheme.typography.titleLarge)
                Text("Código escaneado", style = MaterialTheme.typography.labelLarge)
                Text(barcode, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Cobra esta venta con el importe, o guarda el producto si ya conoces el nombre.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Importe", style = MaterialTheme.typography.labelLarge)
                Numpad(amount, { amount = it }, decimal = true, onSubmit = ::submit)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f))
                    PosButton("Agregar a esta venta", ::submit, primary = true, modifier = Modifier.weight(1f))
                }
                PosButton("Guardar en catálogo", onSaveToCatalog, modifier = Modifier.fillMaxWidth())
                if (openAmountAvailable) {
                    PosButton("Usar Monto abierto", onOpenAmount, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

