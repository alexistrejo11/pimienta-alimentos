package io.github.alexistrejo.pimienta.pos.desktop.ui.sale
import io.github.alexistrejo.pimienta.pos.desktop.ui.common.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.alexistrejo.pimienta.pos.domain.*

// Displays the editable draft sale and leaves payment to the next workspace state.
@Composable
internal fun CartPanel(
    modifier: Modifier,
    cart: List<CartLine>,
    discount: SaleDiscountDraft?,
    onChange: (List<CartLine>) -> Unit,
    onShowCatalog: (() -> Unit)? = null,
    checkout: () -> Unit,
) {
    val gross = cart.totalCentavos()
    val draft = discount
    val quote = draft?.let { SaleCalculator.quote(it.mode, cart, it.targetCentavos) }
    val accepted = quote as? DiscountQuote.Accepted
    val blocked = quote as? DiscountQuote.Blocked
    val total = accepted?.chargeCentavos ?: gross
    val layout = LocalSaleLayout.current
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().padding(layout.cartPadding)) {
            // Compact header: region title plus a quiet article count, matching the catalog split.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f, fill = false)) {
                    Text("Carrito", style = MaterialTheme.typography.titleSmall)
                    Text(
                        cartCountLabel(cart),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onShowCatalog != null) {
                        PosButton(
                            label = "◀ Ver catálogo",
                            click = onShowCatalog,
                            primary = true,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                    // Same clear-cart action that used to live in the footer; no extra confirmation existed.
                    PosButton(
                        label = "Vaciar",
                        click = { onChange(emptyList()) },
                        enabled = cart.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(layout.cartGap - 2.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Spacer(Modifier.height(layout.cartGap))

            if (cart.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Sin productos",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Escanea o toca un producto",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(cart, key = { it.lineKey }) { line ->
                        val quantityLocked = line.lineType == SaleLineType.OPEN_AMOUNT
                        CartLineRow(
                            line,
                            decrease = {
                                onChange(cart.mapNotNull { current ->
                                    if (current.lineKey != line.lineKey) current
                                    else if (quantityLocked || current.quantity == 1) null
                                    else current.copy(quantity = current.quantity - 1)
                                })
                            },
                            increase = {
                                if (!quantityLocked) {
                                    onChange(cart.map { current ->
                                        if (current.lineKey == line.lineKey) current.copy(quantity = current.quantity + 1) else current
                                    })
                                }
                            },
                            quantityAdjustable = !quantityLocked,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = layout.cartGap + 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (draft == null || accepted == null) {
                    Text("Total", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        Money.format(total),
                        style = if (layout.roomy) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        TotalLine("Venta bruta", Money.format(gross))
                        TotalLine("${draft.mode.summaryLabel()} · ${draft.reason}", "− ${Money.format(accepted.discountCentavos)}")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        TotalLine("Monto a cobrar", Money.format(accepted.chargeCentavos), emphasized = true)
                    }
                }
            }
            blocked?.let { Text(discountBlockMessage(it.block, it.lineNames), color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(layout.cartGap))
            PosButton(
                "Cobrar ${Money.format(total)}",
                checkout,
                enabled = cart.isNotEmpty() && blocked == null,
                primary = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = layout.checkoutButton),
                textStyle = if (layout.roomy) MaterialTheme.typography.titleLarge else null,
            )
        }
    }
}


// Aligns monetary summary labels and values in compact operational rows.
@Composable
private fun TotalLine(label: String, value: String, emphasized: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}


// Keeps quantities inline so a cashier can adjust a line without navigating away.
@Composable
internal fun CartLineRow(
    line: CartLine,
    decrease: () -> Unit,
    increase: () -> Unit,
    quantityAdjustable: Boolean = true,
) {
    val layout = LocalSaleLayout.current
    val type = MaterialTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = layout.cartRowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(layout.cartLineGap)) {
            Text(line.name, style = type.titleSmall.scaled(layout.cartTextScale), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${line.quantity} × ${Money.format(line.unitPriceCentavos)}",
                style = type.labelMedium.scaled(layout.cartTextScale),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(layout.cartRowGap))
        Text(Money.format(line.subtotalCentavos), style = type.bodyMedium.scaled(layout.cartTextScale), fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(layout.cartRowGap))
        QuantityButton("−", decrease)
        // Fixed minimum width keeps the − and + buttons aligned across rows.
        Text(
            "${line.quantity}",
            modifier = Modifier.padding(horizontal = 8.dp).widthIn(min = 20.dp),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
        )
        QuantityButton("+", increase, enabled = quantityAdjustable)
    }
}


// Provides a compact touch target for cart quantities without a pill-shaped control.
@Composable
internal fun QuantityButton(label: String, click: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = click,
        enabled = enabled,
        modifier = Modifier.size(LocalSaleLayout.current.quantityButton),
        shape = MaterialTheme.shapes.extraSmall,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}


// Quiet cart subtitle so the header has a count without competing with the title.
private fun cartCountLabel(cart: List<CartLine>): String {
    val count = cart.sumOf { it.quantity }
    return when (count) {
        0 -> "Sin artículos"
        1 -> "1 artículo"
        else -> "$count artículos"
    }
}

// Sums the immutable price snapshots already captured in the draft cart.
internal fun List<CartLine>.totalCentavos(): Long = SaleCalculator.grossCentavos(this)

// Supplies filled inputs with the POS surface treatment instead of a heavy outline.
