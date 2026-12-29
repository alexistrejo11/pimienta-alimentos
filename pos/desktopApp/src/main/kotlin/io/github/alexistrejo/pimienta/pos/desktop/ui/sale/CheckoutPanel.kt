package io.github.alexistrejo.pimienta.pos.desktop.ui.sale
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.domain.*
import kotlinx.coroutines.delay

// Collects payment methods and cash inputs, positioned cleanly without redundant top headers or vertical scrolling.
@Composable
internal fun Checkout(
    modifier: Modifier,
    total: Long,
    courtesy: Boolean,
    busy: Boolean,
    method: PaymentMethod,
    onMethodChanged: (PaymentMethod) -> Unit,
    tendered: String,
    onTenderedChanged: (String) -> Unit,
    back: () -> Unit,
    confirm: (PaymentMethod, Long) -> Unit,
) {
    val tenderedMoney = Money.fromInput(tendered) ?: 0
    val layout = LocalSaleLayout.current
    val actionPadding = if (layout.roomy) PaddingValues(horizontal = 12.dp, vertical = 12.dp) else null

    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().padding(layout.checkoutPadding)) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(layout.checkoutGap),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = MaterialTheme.shapes.extraSmall,
                        )
                        .padding(horizontal = if (layout.roomy) 16.dp else 10.dp, vertical = layout.checkoutGap),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Total a cobrar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(Money.format(total), style = if (layout.roomy) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                }
                if (!courtesy) Row(horizontalArrangement = Arrangement.spacedBy(layout.checkoutGap)) {
                    PosButton(
                        "Efectivo",
                        { onMethodChanged(PaymentMethod.CASH) },
                        method == PaymentMethod.CASH,
                        modifier = Modifier.weight(1f),
                        contentPadding = actionPadding ?: PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    )
                    PosButton(
                        "Tarjeta externa",
                        { onMethodChanged(PaymentMethod.EXTERNAL_CARD_MP) },
                        method == PaymentMethod.EXTERNAL_CARD_MP,
                        modifier = Modifier.weight(1f),
                        contentPadding = actionPadding ?: PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (courtesy) {
                    Text("Cortesía autorizada · no se recibe efectivo ni tarjeta", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (method == PaymentMethod.CASH) {
                    CashPayment(tendered, onTenderedChanged, total, keyboardEnabled = !busy)
                } else {
                    ExternalCardNotice()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Spacer(Modifier.height(layout.checkoutGap))
            Row(horizontalArrangement = Arrangement.spacedBy(layout.checkoutGap)) {
                PosButton(
                    "Volver",
                    back,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    contentPadding = actionPadding ?: PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    textStyle = if (layout.roomy) MaterialTheme.typography.titleMedium else null,
                )
                PosButton(
                    if (busy) "Confirmando…" else if (courtesy) "Confirmar cortesía" else "Confirmar cobro",
                    { confirm(if (courtesy) PaymentMethod.CORTESIA else method, if (courtesy) 0 else if (method == PaymentMethod.CASH) tenderedMoney else total) },
                    enabled = !busy && (courtesy || method != PaymentMethod.CASH || tenderedMoney >= total),
                    primary = true,
                    modifier = Modifier.weight(1.5f),
                    contentPadding = actionPadding ?: PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    textStyle = if (layout.roomy) MaterialTheme.typography.titleMedium else null,
                )
            }
        }
    }
}


// Combines numeric entry, denomination shortcuts, and the resulting change for cash.
@Composable
internal fun CashPayment(value: String, changed: (String) -> Unit, total: Long, keyboardEnabled: Boolean = true) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val twoColumns = maxWidth >= 480.dp
        if (twoColumns) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CashEntry(Modifier.weight(1f), value, changed, total, keyboardEnabled)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CashEntry(Modifier.fillMaxWidth(), value, changed, total, keyboardEnabled)
            }
        }
    }
}


// Renders direct numeric entry for cash without calling the system keyboard.
@Composable
internal fun CashEntry(modifier: Modifier, value: String, changed: (String) -> Unit, total: Long = 0, keyboardEnabled: Boolean = true) {
    val received = Money.fromInput(value) ?: 0
    val change = SaleCalculator.changeCentavos(received, total).coerceAtLeast(0)
    val layout = LocalSaleLayout.current
    val labelStyle = if (layout.roomy) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium
    val amountStyle = if (layout.roomy) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium

    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Efectivo recibido", style = labelStyle)
            val displayMoney = if (value.isBlank()) Money.format(0) else Money.format(received)
            Text(displayMoney, style = amountStyle, fontWeight = FontWeight.Bold)
        }
        if (received > total) {
            Spacer(Modifier.height(if (layout.roomy) layout.checkoutGap else 3.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = if (layout.roomy) 16.dp else 8.dp, vertical = if (layout.roomy) 10.dp else 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Cambio a entregar", style = labelStyle, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(Money.format(change), style = amountStyle, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        Spacer(Modifier.height(if (layout.roomy) layout.checkoutGap else 4.dp))
        Numpad(
            value, changed, decimal = true, showDisplay = false, keyHeight = layout.keyHeight, keySpacing = layout.keySpacing,
            keyTextStyle = if (layout.roomy) MaterialTheme.typography.titleLarge else null,
            keyboardEnabled = keyboardEnabled)
    }
}


// Explains the manual approval boundary for the external physical terminal.
@Composable
internal fun ExternalCardNotice() {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.small) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Terminal externa", style = MaterialTheme.typography.titleMedium)
            Text(
                "Confirma este cobro solo después de que Mercado Pago apruebe la operación en su terminal física.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Esta versión no se conecta a la terminal.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}


// Brief confirmation that auto-hides; a new folio replaces the message and restarts the timer.
@Composable
internal fun SaleCompleted(folio: String?, onFinished: (String) -> Unit) {
    var displayed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(folio) {
        if (folio != null) {
            displayed = folio
            delay(3_500)
            onFinished(folio)
        }
    }
    AnimatedVisibility(
        visible = folio != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.primary)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Venta confirmada · ${displayed.orEmpty()} · Ticket en cola de impresión",
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

