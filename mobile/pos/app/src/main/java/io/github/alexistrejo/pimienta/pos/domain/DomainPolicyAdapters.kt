package io.github.alexistrejo.pimienta.pos.domain

import io.github.alexistrejo.pimienta.pos.data.local.PosDatabaseProvider
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity

// Room-side adapters for shared :pos-domain policies, used inside persistence transactions only.

fun SaleTicketPolicy.shouldQueueAutomaticSaleTicket(
    kitchenTicketFilterEnabled: Boolean,
    lines: List<CartLine>,
    productsById: Map<String, ProductEntity>,
): Boolean = shouldQueueAutomaticSaleTicket(
    kitchenTicketFilterEnabled = kitchenTicketFilterEnabled,
    lines = lines,
    hasDistinctBarcodeById = { id -> productsById[id]?.hasDistinctBarcode() == true },
)

fun TrainingModePolicy.isEnrolled(provider: PosDatabaseProvider): Boolean =
    provider.database(RuntimeMode.PRODUCTION).syncDao().state()?.baseUrl != null
