package io.github.alexistrejo.pimienta.pos.desktop.ui.sale
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.theme.PosLogoImage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterPreferences
import kotlinx.coroutines.delay

// Polls the saved Desktop printer target for the sale status bar.
@Composable
internal fun rememberLivePrinterStatus(
    mode: RuntimeMode,
    printerPreferences: DesktopPrinterPreferences? = null,
): Pair<String, Boolean> {
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(mode, printerPreferences) {
        while (true) {
            delay(2_000)
            refresh++
        }
    }
    return remember(refresh, mode, printerPreferences) {
        val target = printerPreferences?.target()
        when {
            target != null -> "Impresora lista" to false
            mode == RuntimeMode.SANDBOX -> "Impresora simulada" to false
            else -> "Sin impresora" to true
        }
    }
}

// Keeps operational status visible in a compact collapsible top bar.
@Composable
internal fun StatusBar(
    cashier: String,
    pending: Int,
    syncLabel: String,
    landscape: Boolean,
    openManager: () -> Unit,
    openDevices: () -> Unit,
    openWithdrawal: () -> Unit,
    withdrawalEnabled: Boolean,
    printerLabel: String,
    printerAlert: Boolean,
    scannerLabel: String,
    deviceVisibleCode: String? = null,
    onSyncNow: () -> Unit = {},
    syncBusy: Boolean = false,
    onReprintLastTicket: () -> Unit = {},
    reprintBusy: Boolean = false,
    onDiscount: () -> Unit = {},
    discountEnabled: Boolean = false,
    discountLabel: String = "Descuento / cortesía",
    onClearDiscount: (() -> Unit)? = null,
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val layout = LocalSaleLayout.current
    val headerBtnPadding = if (layout.roomy) PaddingValues(horizontal = 14.dp, vertical = 8.dp) else PaddingValues(horizontal = 10.dp, vertical = 4.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { expanded = !expanded }
            .padding(horizontal = layout.barPaddingH, vertical = layout.barPaddingV),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(layout.barGap),
        ) {
            PosLogoImage(Modifier.size(layout.logoSize))
            Text(
                if (landscape) "Punto de Venta" else "POS",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(layout.barGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(if (landscape) "Turno: $cashier" else cashier)
                StatusChip(printerLabel, alert = printerAlert)
                if (!expanded && (pending > 0 || syncLabel.contains("desactualizado", ignoreCase = true))) {
                    StatusChip(syncLabel, alert = syncLabel.contains("desactualizado", ignoreCase = true))
                }
            }
            PosButton(
                label = if (expanded) "Ocultar ▲" else "Acciones ▼",
                click = { expanded = !expanded },
                contentPadding = headerBtnPadding,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(layout.barGap),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(layout.barGap),
                ) {
                    // Keep this row alphabetical by the idle label so cashiers can scan it.
                    PosButton(discountLabel, onDiscount, enabled = discountEnabled, contentPadding = headerBtnPadding)
                    PosButton("Dispositivos", openDevices, contentPadding = headerBtnPadding)
                    PosButton("Panel Manager", openManager, contentPadding = headerBtnPadding)
                    if (onClearDiscount != null) {
                        PosButton("Quitar descuento", onClearDiscount, contentPadding = headerBtnPadding)
                    }
                    PosButton("Sangría", openWithdrawal, enabled = withdrawalEnabled, contentPadding = headerBtnPadding)
                    PosButton(if (syncBusy) "Sincronizando…" else "Sincronizar", onSyncNow, enabled = !syncBusy, contentPadding = headerBtnPadding)
                    PosButton(if (reprintBusy) "Imprimiendo…" else "Último ticket", onReprintLastTicket, enabled = !reprintBusy, contentPadding = headerBtnPadding)
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(layout.barGap),
                ) {
                    StatusChip(syncLabel, alert = syncLabel.contains("desactualizado", ignoreCase = true))
                    StatusChip(deviceVisibleCode?.takeIf { it.isNotBlank() } ?: "Sin código")
                    StatusChip(scannerLabel)
                }
            }
        }
    }
}

