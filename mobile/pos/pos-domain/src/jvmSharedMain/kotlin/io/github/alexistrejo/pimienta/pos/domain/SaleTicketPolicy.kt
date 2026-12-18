package io.github.alexistrejo.pimienta.pos.domain

// Decides whether a confirmed sale should enqueue an automatic ticket print job.
object SaleTicketPolicy {
    fun shouldQueueAutomaticSaleTicket(
        kitchenTicketFilterEnabled: Boolean,
        lines: List<CartLine>,
        hasDistinctBarcodeById: (String) -> Boolean,
    ): Boolean {
        if (!kitchenTicketFilterEnabled) return true
        return lines.any { lineRequiresKitchenTicket(it, hasDistinctBarcodeById) }
    }

    fun shouldQueueAutomaticSaleTicket(
        kitchenTicketFilterEnabled: Boolean,
        lines: List<CartLine>,
        productsById: Map<String, Product>,
    ): Boolean = shouldQueueAutomaticSaleTicket(
        kitchenTicketFilterEnabled = kitchenTicketFilterEnabled,
        lines = lines,
        hasDistinctBarcodeById = { id -> productsById[id]?.hasDistinctBarcode() == true },
    )

    // Prepared / internal catalog lines and open amounts need a ticket; packaged goods with supplier barcode do not.
    fun lineRequiresKitchenTicket(line: CartLine, hasDistinctBarcodeById: (String) -> Boolean): Boolean =
        when (line.lineType) {
            SaleLineType.OPEN_AMOUNT -> true
            SaleLineType.PENDING_CATALOG -> false
            SaleLineType.CATALOG -> {
                val productId = line.productId ?: return false
                !hasDistinctBarcodeById(productId)
            }
        }
}
