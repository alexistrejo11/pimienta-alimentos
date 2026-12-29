package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.alexistrejo.pimienta.pos.desktop.presentation.CountStage
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ManagerHolder
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PinCheck
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ScreenPorts
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ShiftCloseHolder
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseCalculator
import kotlinx.coroutines.delay

// Handles the operational cash summary, blind count, rejection, and final approval.
// Amounts always show here, even when the Admin hides money in the rest of the panel.
@Composable
internal fun ZClosePanel(
    shift: Shift,
    manager: LocalUser,
    users: List<LocalUser>,
    summary: DashboardSummary?,
    ports: ScreenPorts,
    managerHolder: ManagerHolder,
    refresh: () -> Unit,
    onShiftClosed: () -> Unit,
    modifier: Modifier
) {
    var zCloseOpen by rememberSaveable(shift.id) { mutableStateOf(false) }
    var withdrawalsOpen by rememberSaveable(shift.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // The holder owns the blind-count draft; its snapshot lives as long as the window.
    val createHolder = { saved: String? -> ShiftCloseHolder(shift, ports.shiftClose, ports.scheduler, scope, ports.io, saved) }
    val holder = rememberSaveable(shift.id, saver = Saver<ShiftCloseHolder, String>(save = { it.snapshot() }, restore = { createHolder(it) })) {
        createHolder(null)
    }
    val ui by holder.state.collectAsState()
    val close = ui.breakdown

    LaunchedEffect(holder, summary) { holder.refresh() }

    // Shift metrics and the two entry points: withdrawals list and the blind count.
    Surface(modifier, color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Corte del turno", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Resumen del turno activo (${shift.id.take(4).uppercase()}). El arqueo y el detalle de ventas se muestran al validar el cierre, después del conteo ciego.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val shiftSummary = close
            if (shiftSummary == null) {
                Text("Cargando resumen del turno…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                MetricTiles(
                    listOf(
                        "Ventas netas" to Money.format(shiftSummary.netCentavos),
                        "Ventas brutas" to Money.format(shiftSummary.grossCentavos),
                        "Descuentos / cortesías" to Money.format(shiftSummary.discountsCentavos),
                        "Tickets" to shiftSummary.ticketCount.toString(),
                        "Efectivo cobrado" to Money.format(shiftSummary.cashSalesCentavos),
                        "Tarjeta" to Money.format(shiftSummary.cardSalesCentavos),
                        "Sangrías" to "${shiftSummary.withdrawalCount} · ${Money.format(shiftSummary.withdrawalsCentavos)}",
                        "Ventas canceladas" to shiftSummary.cancelledCount.toString(),
                        "Efectivo esperado" to Money.format(shiftSummary.expectedCashCentavos),
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PosButton("Ver sangrías del turno", { withdrawalsOpen = true }, modifier = Modifier.weight(1f))
                PosButton("Iniciar cierre de turno", { zCloseOpen = true }, primary = true, modifier = Modifier.weight(1f))
            }
        }
    }

    if (zCloseOpen) {
        ZCloseDialog(
            shift = shift,
            manager = manager,
            users = users,
            holder = holder,
            verifyPin = ports.pinCheck,
            training = ports.training,
            onDismiss = {
                holder.resetDialog()
                zCloseOpen = false
            },
            onApprovedAndClosed = {
                zCloseOpen = false
                refresh()
                onShiftClosed()
            }
        )
    }

    if (withdrawalsOpen) {
        Dialog(onDismissRequest = { withdrawalsOpen = false }) {
            Surface(Modifier.widthIn(max = 720.dp), color = MaterialTheme.colorScheme.surface) {
                WithdrawalsPanel(shift, managerHolder, Modifier.fillMaxWidth().padding(8.dp))
            }
        }
    }
}

// Shows the cash-drawer formula only after a blind count is submitted.
@Composable
private fun ShiftCashBreakdown(close: ShiftCloseBreakdown) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Arqueo de efectivo", style = MaterialTheme.typography.titleMedium)
        BreakdownLine("Fondo inicial", close.openingCashCentavos)
        BreakdownLine("(+) Efectivo cobrado", close.cashSalesCentavos)
        if (close.cancelledCount > 0) {
            BreakdownLine("Canceladas efectivo (${close.cancelledCount})", close.cancelledCashCentavos, alreadyExcluded = true)
        }
        BreakdownLine("(-) Sangrías (${close.withdrawalCount})", close.withdrawalsCentavos)
        BreakdownLine("(=) Efectivo esperado", close.expectedCashCentavos, emphasized = true)
    }
}

// Shows sales breakdown only on close validation, not while preparing the blind count.
@Composable
private fun ShiftCommercialBreakdown(close: ShiftCloseBreakdown) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Ventas del turno", style = MaterialTheme.typography.titleMedium)
            BreakdownLine("Venta bruta (${close.ticketCount} tickets)", close.grossCentavos)
            BreakdownLine("(-) Descuentos / cortesías", close.discountsCentavos)
            BreakdownLine("(=) Venta neta", close.netCentavos, emphasized = true)
            BreakdownLine("Efectivo", close.cashSalesCentavos)
            BreakdownLine("Tarjeta", close.cardSalesCentavos)
            BreakdownLine("Cortesías (bruto regalado)", close.courtesyGrossCentavos)
            BreakdownLine("Catálogo", close.catalogCentavos)
            BreakdownLine("Monto abierto (${close.openAmountQuantity})", close.openAmountCentavos)
            BreakdownLine("Sin catalogar (${close.pendingCatalogQuantity})", close.pendingCatalogCentavos)
        }
    }
}

// One label/amount line of the Corte Z breakdown; emphasized lines are totals.
@Composable
private fun BreakdownLine(label: String, amount: Long, emphasized: Boolean = false, alreadyExcluded: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            if (alreadyExcluded) "$label · ya fuera del esperado" else label,
            style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            Money.format(amount),
            style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

// Displays the blind count and manager approval workflow in a modal dialog.
@Composable
private fun ZCloseDialog(
    shift: Shift,
    manager: LocalUser,
    users: List<LocalUser>,
    holder: ShiftCloseHolder,
    verifyPin: PinCheck,
    training: Boolean,
    onDismiss: () -> Unit,
    onApprovedAndClosed: () -> Unit,
) {
    val ui by holder.state.collectAsState()
    val stage = ui.stage
    val attempt = ui.attempt
    val liveClose = ui.breakdown
    val message = ui.message
    var rejectionReason by rememberSaveable(shift.id) { mutableStateOf("") }
    val (rejectionReasonInteraction, forceRejectionReasonKeyboard) = rememberForceSoftKeyboardInteractionSource()
    var autoExitSeconds by rememberSaveable(shift.id) { mutableIntStateOf(5) }

    // A rejected count goes back to counting, so the old reason no longer applies.
    LaunchedEffect(stage) {
        if (stage == CountStage.COUNTING) rejectionReason = ""
    }

    // Auto-exits to shift opening after sealing the shift in CountStage.COMPLETED.
    LaunchedEffect(stage) {
        if (stage == CountStage.COMPLETED) {
            while (autoExitSeconds > 0) {
                delay(1000)
                autoExitSeconds--
            }
            onApprovedAndClosed()
        }
    }

    Dialog(onDismissRequest = { /* Prevent accidental dismiss on backdrop click for security */ }) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (stage) {
                    // Blind count: the expected amount and difference stay hidden.
                    CountStage.OPEN, CountStage.COUNTING -> {
                        Text("Conteo ciego de caja", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Captura el efectivo físico en cajón. No se muestra el monto esperado ni la diferencia.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Numpad(ui.count, holder::setCount, decimal = true, keyboardEnabled = !ui.working)
                        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f))
                            PosButton("Enviar a validación", holder::submit, enabled = !ui.working, primary = true, modifier = Modifier.weight(1f))
                        }
                    }
                    // Manager validation: full breakdown, difference, reject or approve with PIN.
                    CountStage.VALIDATION -> {
                        val counted = attempt?.totalCentavos ?: 0
                        val expected = liveClose?.expectedCashCentavos ?: 0L
                        Text("Validar cierre de turno · ${manager.displayName}", style = MaterialTheme.typography.titleLarge)
                        liveClose?.let {
                            ShiftCommercialBreakdown(it)
                            ShiftCashBreakdown(it)
                        }
                        Text("Conteo físico: ${Money.format(counted)}")
                        Text(
                            "Diferencia: ${Money.format(ShiftCloseCalculator.differenceCentavos(counted, expected))}",
                            fontWeight = FontWeight.Bold,
                        )
                        OutlinedTextField(
                            value = rejectionReason,
                            onValueChange = { rejectionReason = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { if (it.isFocused) forceRejectionReasonKeyboard() },
                            interactionSource = rejectionReasonInteraction,
                            label = { Text("Motivo si se devuelve a corrección") },
                            colors = formFieldColors(),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { holder.setPrintSummaryTicket(!ui.printSummaryTicket) }
                        ) {
                            Checkbox(checked = ui.printSummaryTicket, onCheckedChange = holder::setPrintSummaryTicket)
                            Spacer(Modifier.width(6.dp))
                            Text("Imprimir ticket de cierre de turno", style = MaterialTheme.typography.bodyMedium)
                        }
                        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosButton(
                                "Devolver a corrección",
                                { holder.reject(rejectionReason) },
                                modifier = Modifier.weight(1f)
                            )
                            PosButton("Aprobar con PIN", holder::requestPin, primary = true, modifier = Modifier.weight(1f))
                        }
                    }
                    // Sealed shift: final summary and the countdown back to shift opening.
                    CountStage.COMPLETED -> {
                        val counted = attempt?.totalCentavos ?: 0
                        val expected = liveClose?.expectedCashCentavos ?: 0L
                        val diff = ShiftCloseCalculator.differenceCentavos(counted, expected)

                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "✓ Turno cerrado",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    "El turno ha sido sellado correctamente en la base de datos local.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }

                        Text("Resumen del cierre", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Conteo físico en caja: ${Money.format(counted)}")
                        Text("Efectivo esperado: ${Money.format(expected)}")
                        Text(
                            "Diferencia final: ${Money.format(diff)}",
                            fontWeight = FontWeight.Bold,
                            color = if (diff == 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )

                        if (ui.printSummaryTicket) {
                            Text(
                                "Se ha enviado el ticket de cierre de turno a la cola de impresión.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            if (autoExitSeconds > 0) "Saliendo automáticamente a la pantalla de inicio en ${autoExitSeconds}s..."
                            else "Regresando a la pantalla de inicio...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        PosButton(
                            label = if (autoExitSeconds > 0) "Finalizar y salir al inicio (${autoExitSeconds}s) →" else "Finalizando...",
                            click = {
                                onApprovedAndClosed()
                            },
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (ui.pinRequested && attempt != null) {
        ManagerPinDialog(
            users = users,
            title = "Firmar y cerrar turno",
            initialManager = manager,
            verifyPin = verifyPin,
            training = training,
            onDismiss = holder::dismissPin,
            onApproved = holder::approve,
        )
    }
}
