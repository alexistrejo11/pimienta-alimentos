package io.github.alexistrejo.pimienta.pos.data.sync

// Decides which device catalog calls an edit needs. Unchanged sides are skipped.
data class ProductEditPlan(val rename: Boolean, val offer: Boolean)

// Blank or equal to the SKU means the scanner uses the SKU. The SKU itself is not stored again.
fun catalogBarcode(raw: String?, sku: String): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (trimmed.equals(sku, ignoreCase = true)) null else trimmed
}

// Code the cashier can scan: the barcode when one exists, otherwise the SKU.
fun scanCode(barcode: String?, sku: String): String =
    barcode?.trim()?.takeIf { it.isNotEmpty() } ?: sku

fun planProductEdit(
    originalName: String,
    originalPriceCentavos: Long,
    originalControlled: Boolean,
    originalBarcode: String?,
    sku: String,
    name: String,
    priceCentavos: Long,
    controlled: Boolean,
    barcode: String?,
    originalCategory: String = "",
    category: String = "",
): ProductEditPlan = ProductEditPlan(
    rename = name.trim() != originalName.trim() || catalogBarcode(barcode, sku) != catalogBarcode(originalBarcode, sku),
    offer = priceCentavos != originalPriceCentavos ||
        controlled != originalControlled ||
        category.trim().isNotEmpty() && !category.trim().equals(originalCategory.trim(), ignoreCase = true),
)
