package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ManagerHolder
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.Shift
import kotlinx.coroutines.launch

// Displays real tickets from the current shift and queues reprints locally.
@Composable
internal fun HistoryPanel(shift: Shift, manager: LocalUser, holder: ManagerHolder, modifier: Modifier) {
    val ui by holder.state.collectAsState()
    val sales = ui.sales
    val message = ui.historyMessage
    var query by rememberSaveable { mutableStateOf("") }
    val (queryInteraction, forceQueryKeyboard) = rememberForceSoftKeyboardInteractionSource()
    var pageSize by rememberSaveable(query) { mutableIntStateOf(10) }
    var cancelSaleId by rememberSaveable { mutableStateOf<String?>(null) }
    val cancelSale = remember(cancelSaleId, sales) { sales.firstOrNull { it.id == cancelSaleId } }

    LaunchedEffect(holder, shift.id) { holder.loadSales(shift.id) }

    // Partial folio search, paged ten tickets at a time.
    val filtered = remember(sales, query) {
        sales.filter { query.isBlank() || it.folio.contains(query, ignoreCase = true) }
    }
    val visibleSales = remember(filtered, pageSize) { filtered.take(pageSize) }

    Surface(modifier, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Historial del turno", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Historial exclusivo de ventas del turno activo (${shift.id.take(4).uppercase()}). Muestra los tickets generados durante este turno.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!manager.isAdmin) {
                Text(
                    "Solo un Administrador puede cancelar ventas en efectivo. Puedes consultar y reimprimir.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) forceQueryKeyboard() },
                interactionSource = queryInteraction,
                label = { Text("Buscar por folio (búsqueda parcial)") },
                placeholder = { Text("Ej. 0001") },
                singleLine = true,
                colors = catalogFieldColors(),
            )

            if (filtered.isEmpty()) {
                EmptySurface("No se encontraron tickets en este turno para la búsqueda.")
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(visibleSales, key = { it.id }) { sale ->
                        SaleHistoryRow(
                            sale = sale,
                            onReprint = { holder.reprintSale(sale.id) },
                            onCancel = if (manager.isAdmin) {
                                { cancelSaleId = sale.id }
                            } else {
                                null
                            },
                        )
                    }
                    if (filtered.size > visibleSales.size) {
                        item {
                            Spacer(Modifier.height(4.dp))
                            PosButton(
                                label = "Mostrar más (${visibleSales.size} de ${filtered.size})",
                                click = { pageSize += 10 },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (manager.isAdmin) {
        cancelSale?.let { sale ->
            CancellationDialog(
                sale = sale,
                authorizer = manager,
                cancel = { reason -> holder.cancelCashSale(shift.id, sale, manager, reason) },
                onDismiss = { cancelSaleId = null },
                onDone = { cancelSaleId = null },
            )
        }
    }
}

// Renders one sale row; Cancelar efectivo only when an Admin opened Manager.
@Composable
private fun SaleHistoryRow(
    sale: Sale,
    onReprint: () -> Unit,
    onCancel: (() -> Unit)?,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraSmall) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sale.folio, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(Money.format(sale.totalCentavos), fontWeight = FontWeight.Bold)
            }
            Text("${sale.paymentMethod} · ${if (sale.status == "CANCELLED") "CANCELADA" else "CONFIRMADA"}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PosButton(
                    "Reimprimir",
                    onReprint,
                    modifier = Modifier.weight(1f),
                )
                if (onCancel != null && sale.paymentMethod == "CASH" && sale.status != "CANCELLED") {
                    PosButton("Cancelar efectivo", onCancel, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// Admin already signed into Manager; only the mandatory reason is collected here.
@Composable
private fun CancellationDialog(
    sale: Sale,
    authorizer: LocalUser,
    cancel: suspend (reason: String) -> Boolean,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
) {
    var reason by rememberSaveable { mutableStateOf("") }
    val (reasonInteraction, forceReasonKeyboard) = rememberForceSoftKeyboardInteractionSource()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    // Blocks a second confirmation while the first cancellation is still being saved.
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Cancelar venta en efectivo", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Autoriza ${authorizer.displayName}. El ticket se conserva como cancelado y se revierte el inventario.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) forceReasonKeyboard() },
                    interactionSource = reasonInteraction,
                    label = { Text("Motivo obligatorio") },
                    singleLine = true,
                    colors = catalogFieldColors(),
                )
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosButton("Cerrar", onDismiss, modifier = Modifier.weight(1f))
                    PosButton(
                        "Confirmar cancelación",
                        {
                            if (working) return@PosButton
                            if (reason.isBlank()) {
                                message = "Captura el motivo de la cancelación."
                            } else {
                                working = true
                                scope.launch {
                                    if (cancel(reason)) {
                                        onDone()
                                    } else {
                                        message = "No se pudo cancelar la venta."
                                        working = false
                                    }
                                }
                            }
                        },
                        enabled = !working,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
