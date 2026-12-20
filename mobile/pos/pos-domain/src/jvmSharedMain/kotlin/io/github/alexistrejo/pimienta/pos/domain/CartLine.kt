package io.github.alexistrejo.pimienta.pos.domain

import kotlinx.serialization.Serializable

// Distinguishes catalog lines from unknown-barcode exceptions captured at the register.
@Serializable
enum class SaleLineType { CATALOG, PENDING_CATALOG, OPEN_AMOUNT }

// Represents an editable sale line before it becomes an immutable database snapshot.
@Serializable
data class CartLine(
    val productId: String?,
    val name: String,
    val category: String,
    val unitPriceCentavos: Long,
    val stockPolicy: String,
    val quantity: Int,
    val lineType: SaleLineType = SaleLineType.CATALOG,
    val sourceBarcode: String? = null,
    val authorizedByOperatorId: Long? = null,
    val authorizedAtEpochMillis: Long? = null,
    val cartLineId: String = "",
    val authorizedByUserId: String? = null,
    val unitCostCentavos: Long? = null,
) {
    // Stable cart identity for catalog ids or pending barcodes. Open amounts stay unique.
    val lineKey: String
        get() = when (lineType) {
            SaleLineType.CATALOG -> productId.orEmpty()
            SaleLineType.PENDING_CATALOG -> "pending:${sourceBarcode.orEmpty()}:${unitPriceCentavos}"
            SaleLineType.OPEN_AMOUNT -> "open:${cartLineId.ifBlank { "$category:$unitPriceCentavos:$authorizedAtEpochMillis" }}"
        }

    val subtotalCentavos: Long get() = SaleCalculator.lineSubtotalCentavos(unitPriceCentavos, quantity)
}
