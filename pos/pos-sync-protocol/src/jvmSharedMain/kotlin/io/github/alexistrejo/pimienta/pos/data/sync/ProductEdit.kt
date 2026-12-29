package io.github.alexistrejo.pimienta.pos.data.sync

// Code the cashier can scan: the barcode when one exists, otherwise the SKU.
fun scanCode(barcode: String?, sku: String): String =
    barcode?.trim()?.takeIf { it.isNotEmpty() } ?: sku

// Tells whether an offer edit changes anything; an unchanged offer needs no device call.
fun offerChanged(
    originalPriceCentavos: Long,
    originalControlled: Boolean,
    originalCategory: String,
    priceCentavos: Long,
    controlled: Boolean,
    category: String,
): Boolean = priceCentavos != originalPriceCentavos ||
    controlled != originalControlled ||
    category.trim().isNotEmpty() && !category.trim().equals(originalCategory.trim(), ignoreCase = true)
