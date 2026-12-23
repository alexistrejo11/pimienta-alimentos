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
import androidx.compose.ui.focus.onFocusChanged
import io.github.alexistrejo.pimienta.pos.desktop.hardware.DesktopScannerRegistry
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.domain.*
import java.math.BigDecimal

// Creates a POS-sellable product (server in production, local scratch in training).
@Composable
internal fun CreatePosProductDialog(
    categories: List<String>,
    lockedBarcode: String? = null,
    initialPriceCentavos: Long? = null,
    sandbox: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (name: String, category: String, priceCentavos: Long, barcode: String?, controlled: Boolean) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(categories.firstOrNull().orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(initialPriceCentavos?.let { BigDecimal.valueOf(it, 2).toPlainString() } ?: "") }
    var barcode by rememberSaveable { mutableStateOf(lockedBarcode.orEmpty()) }
    var controlled by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    val (nameInteraction, forceNameKeyboard) = rememberForceSoftKeyboardInteractionSource()
    val (barcodeInteraction, forceBarcodeKeyboard) = rememberForceSoftKeyboardInteractionSource()

    val scanner = remember { DesktopScannerRegistry.primary }
    LaunchedEffect(scanner, lockedBarcode) {
        if (scanner == null || lockedBarcode != null) return@LaunchedEffect
        scanner.start()
        scanner.events.collect { read ->
            val code = read.rawValue.trim()
            if (code.isNotBlank()) {
                barcode = code
            }
        }
    }

    fun submit() {
        val cents = Money.fromInput(amount)
        when {
            name.isBlank() -> localError = "Captura el nombre."
            category.isBlank() -> localError = "Elige una categoría de venta."
            cents == null || cents <= 0 -> localError = "Captura un precio válido."
            else -> {
                localError = null
                onSubmit(name.trim(), category, cents, barcode.trim().ifBlank { null }, controlled)
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Nuevo producto", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (sandbox) {
                        "Capacitación: se guarda en esta tablet y desaparece al salir o al reiniciar. No se envía al servidor."
                    } else {
                        "Sin código de barras queda como producto interno."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) forceNameKeyboard() },
                    interactionSource = nameInteraction,
                    label = { Text("Nombre") },
                    singleLine = true,
                    colors = formFieldColors(),
                )
                Text("Categoría", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        PosButton(cat, { category = cat }, selected = category == cat)
                    }
                }
                OutlinedTextField(
                    value = barcode,
                    onValueChange = { if (lockedBarcode == null) barcode = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) forceBarcodeKeyboard() },
                    interactionSource = barcodeInteraction,
                    label = { Text("Código de barras (opcional)") },
                    singleLine = true,
                    readOnly = lockedBarcode != null,
                    colors = formFieldColors(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = controlled, onCheckedChange = { controlled = it })
                    Text("Controla inventario")
                }
                Text("Precio", style = MaterialTheme.typography.labelLarge)
                Numpad(amount, { amount = it }, decimal = true, onSubmit = ::submit)
                (error ?: localError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f), enabled = !busy)
                    PosButton(if (busy) "Guardando…" else "Guardar", ::submit, primary = true, modifier = Modifier.weight(1f), enabled = !busy)
                }
            }
        }
    }
}


// Edits name, category, price, and stock control for one site product.
@Composable
internal fun EditPosProductDialog(
    productName: String,
    categories: List<String>,
    category: String,
    initialBarcode: String,
    initialPriceCentavos: Long,
    initialControlled: Boolean,
    sandbox: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (name: String, category: String, priceCentavos: Long, controlled: Boolean, barcode: String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(productName) }
    var selectedCategory by rememberSaveable { mutableStateOf(category) }
    var barcode by rememberSaveable { mutableStateOf(initialBarcode) }
    var amount by rememberSaveable { mutableStateOf(BigDecimal.valueOf(initialPriceCentavos, 2).toPlainString()) }
    var controlled by rememberSaveable { mutableStateOf(initialControlled) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    val (nameInteraction, forceNameKeyboard) = rememberForceSoftKeyboardInteractionSource()
    val (barcodeInteraction, forceBarcodeKeyboard) = rememberForceSoftKeyboardInteractionSource()

    val scanner = remember { DesktopScannerRegistry.primary }
    LaunchedEffect(scanner, busy) {
        if (scanner == null || busy) return@LaunchedEffect
        scanner.start()
        scanner.events.collect { read ->
            val code = read.rawValue.trim()
            if (code.isNotBlank()) {
                barcode = code
            }
        }
    }

    fun submit() {
        if (busy) return
        val cents = Money.fromInput(amount)
        when {
            name.isBlank() -> localError = "Captura el nombre."
            selectedCategory.isBlank() -> localError = "Elige una categoría de venta."
            cents == null || cents <= 0 -> localError = "Captura un precio válido."
            else -> {
                localError = null
                onSubmit(name.trim(), selectedCategory, cents, controlled, barcode.trim())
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
                Text("Editar producto", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (sandbox) {
                        "Capacitación: el cambio queda en esta tablet y desaparece al salir o al reiniciar."
                    } else {
                        "Nombre y código de barras se comparten. Categoría, precio e inventario son de esta sede."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) forceNameKeyboard() },
                    interactionSource = nameInteraction,
                    label = { Text("Nombre") },
                    singleLine = true,
                    enabled = !busy,
                    colors = formFieldColors(),
                )
                OutlinedTextField(
                    value = barcode,
                    onValueChange = { barcode = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) forceBarcodeKeyboard() },
                    interactionSource = barcodeInteraction,
                    label = { Text("Código de barras") },
                    supportingText = { Text("Opcional. Vacío significa que no tiene código de empaque.") },
                    singleLine = true,
                    enabled = !busy,
                    colors = formFieldColors(),
                )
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
                Numpad(amount, { if (!busy) amount = it }, decimal = true, onSubmit = ::submit)
                (error ?: localError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f), enabled = !busy)
                    PosButton(if (busy) "Guardando…" else "Guardar", ::submit, primary = true, modifier = Modifier.weight(1f), enabled = !busy)
                }
            }
        }
    }
}

