package io.github.alexistrejo.pimienta.pos.desktop.ui.manager
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.alexistrejo.pimienta.pos.domain.*
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PinCheck
import java.math.BigDecimal

// Captures one of the three discount modes, then asks for manager authorization in a separate step.
@Composable
internal fun DiscountAuthorization(
    users: List<LocalUser>,
    lines: List<CartLine>,
    current: SaleDiscountDraft?,
    verifyPin: PinCheck,
    training: Boolean,
    onDismiss: () -> Unit,
    onAuthorized: (SaleDiscountDraft) -> Unit,
) {
    val gross = SaleCalculator.grossCentavos(lines)
    var mode by remember { mutableStateOf(current?.mode ?: DiscountMode.TARGET_AMOUNT) }
    var targetText by remember {
        mutableStateOf(current?.targetCentavos?.let { BigDecimal.valueOf(it, 2).stripTrailingZeros().toPlainString() } ?: "")
    }
    var reason by remember { mutableStateOf(current?.reason ?: "") }
    var authorizing by remember { mutableStateOf(false) }
    val (reasonInteraction, forceReasonKeyboard) = rememberForceSoftKeyboardInteractionSource()
    val needsAmount = mode == DiscountMode.TARGET_AMOUNT
    val targetCentavos = Money.fromInput(targetText)
    val quote = SaleCalculator.quote(mode, lines, if (needsAmount) targetCentavos else null)
    val accepted = quote as? DiscountQuote.Accepted
    val warning = discountWarning(mode, targetText, targetCentavos, quote)
    val canContinue = accepted != null && reason.isNotBlank()

    fun next() {
        if (canContinue) authorizing = true
    }

    // Step 2: the manager reviews what was captured and signs. Going back keeps the draft.
    if (authorizing && accepted != null) {
        ManagerPinDialog(
            users = users,
            title = "Autorizar descuento",
            initialManager = current?.authorizedBy?.takeIf { it.active },
            verifyPin = verifyPin,
            training = training,
            summary = AuthorizationSummary(
                headline = "Cobrar ${Money.format(accepted.chargeCentavos)} · Descuento ${discountLabel(accepted)}",
                detail = "${accepted.mode.summaryLabel()} · ${reason.trim()}",
            ),
            confirmLabel = "Autorizar",
            dismissLabel = "Volver",
            onDismiss = { authorizing = false },
            onApproved = { manager, _ ->
                onAuthorized(
                    SaleDiscountDraft(
                        amountCentavos = accepted.discountCentavos,
                        reason = reason.trim(),
                        authorizedBy = manager,
                        mode = accepted.mode,
                        targetCentavos = if (accepted.mode == DiscountMode.TARGET_AMOUNT) accepted.chargeCentavos else null,
                    )
                )
            },
        )
        return
    }

    // Pieces of step 1, arranged in two columns when there is room for the keypad beside the form.
    val modePicker: @Composable () -> Unit = {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DiscountMode.entries.forEach { option ->
                PosButton(
                    option.dialogLabel(),
                    { mode = option },
                    selected = mode == option,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
    val amountPad: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Monto a cobrar", style = MaterialTheme.typography.labelLarge)
            Numpad(targetText, { targetText = it }, decimal = true, onSubmit = ::next)
        }
    }
    val details: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DiscountQuoteSummary(gross, accepted)
            warning?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    // An untouched amount is a hint, not a mistake.
                    color = if (needsAmount && targetText.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) forceReasonKeyboard() },
                interactionSource = reasonInteraction,
                label = { Text("Motivo obligatorio") },
                singleLine = true,
                colors = formFieldColors(),
            )
        }
    }

    // Step 1: mode, amount and reason.
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            val wide = maxWidth >= 640.dp
            Surface(
                modifier = Modifier.widthIn(max = if (wide) 760.dp else 520.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Descuento / cortesía", style = MaterialTheme.typography.titleLarge)
                    // The actions below stay fixed even if this body has to scroll.
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        modePicker()
                        if (wide && needsAmount) {
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                Box(Modifier.weight(1f)) { details() }
                                Box(Modifier.weight(1f)) { amountPad() }
                            }
                        } else {
                            if (needsAmount) amountPad()
                            details()
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosButton("Cancelar", onDismiss, modifier = Modifier.weight(1f))
                        PosButton("Continuar", ::next, enabled = canContinue, primary = true, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// Live charge and discount for the mode the operator is about to authorize.
@Composable
private fun DiscountQuoteSummary(gross: Long, accepted: DiscountQuote.Accepted?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SummaryLine("Venta bruta", Money.format(gross))
            if (accepted != null) {
                SummaryLine("Descuento", "− ${discountLabel(accepted)}")
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                SummaryLine("Monto a cobrar", Money.format(accepted.chargeCentavos), emphasized = true)
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, emphasized: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        val style = if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
        val color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        val weight = if (emphasized) FontWeight.Bold else FontWeight.Normal
        Text(label, style = style, color = color, fontWeight = weight)
        Text(value, style = style, color = color, fontWeight = weight)
    }
}

private fun discountLabel(accepted: DiscountQuote.Accepted): String =
    Money.format(accepted.discountCentavos) + if (accepted.mode == DiscountMode.FULL_COURTESY) " (100%)" else ""

// Selector copy. The cart uses a shorter label for a custom charge.
private fun DiscountMode.dialogLabel(): String = when (this) {
    DiscountMode.FULL_COURTESY -> "Cortesía total"
    DiscountMode.AT_COST -> "Cobro al costo"
    DiscountMode.TARGET_AMOUNT -> "Monto a cobrar"
}

// Explains why Continuar stays disabled, including a $0 target that belongs on cortesía total.
private fun discountWarning(
    mode: DiscountMode,
    targetText: String,
    targetCentavos: Long?,
    quote: DiscountQuote,
): String? {
    if (mode == DiscountMode.TARGET_AMOUNT) {
        when {
            targetText.isBlank() -> return "Captura el monto a cobrar."
            targetCentavos == null -> return "Captura un monto válido."
            targetCentavos == 0L -> return "Para cobrar $0 selecciona Cortesía total."
        }
    }
    return (quote as? DiscountQuote.Blocked)?.let { discountBlockMessage(it.block, it.lineNames) }
}
