package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PaymentEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleCancellationEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleDiscountEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftCloseEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

// Builds SHIFT_OPENED and SALE_CONFIRMED payload JSON byte-identical to Mobile's OutboxPayloadBuilder.
// Temporary local copy until the shared encoder of :pos-sync-protocol (M3) exists; guarded by the M1 goldens.
internal object DesktopOutboxPayloads {
    private val json = Json { explicitNulls = true }

    fun shiftOpened(shift: ShiftEntity): String = encode(
        buildJsonObject {
            put("shiftId", shift.id)
            put("cashierOperatorId", shift.cashierId)
            put("openingCashCentavos", shift.openingCashCentavos)
        }
    )

    fun saleConfirmed(
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        payment: PaymentEntity,
        discount: SaleDiscountEntity?,
        products: Map<String, ProductEntity>,
    ): String = encode(
        buildJsonObject {
            put("saleId", sale.id)
            put("folio", sale.folio)
            put("cashierOperatorId", sale.cashierId)
            put("grossCentavos", sale.grossCentavos)
            put("discountCentavos", sale.discountCentavos)
            put("totalCentavos", sale.totalCentavos)
            put("status", sale.status)
            put("lines", JsonArray(lines.map { linePayload(it, products[it.productId]) }))
            put("payments", JsonArray(listOf(paymentPayload(sale, payment))))
            put("discount", discount?.let { discountPayload(it) } ?: JsonNull)
        }
    )

    fun saleCancelled(sale: SaleEntity, cancellation: SaleCancellationEntity): String = encode(
        buildJsonObject {
            put("saleId", sale.id)
            put("reason", cancellation.reason)
            put("authorizedByUserId", cancellation.authorizedByUserId)
            put("authorizedByRole", cancellation.authorizedByRole)
        }
    )

    fun wasteRecorded(movement: InventoryMovementEntity, product: ProductEntity, reason: String): String =
        inventoryMovementPayload(movement, product, reason)

    fun restockRecorded(movement: InventoryMovementEntity, product: ProductEntity, reason: String): String =
        inventoryMovementPayload(movement, product, reason)

    fun cashCountSubmitted(attempt: CashCountAttemptEntity): String = encode(
        buildJsonObject {
            put("attemptId", attempt.id)
            put("totalCentavos", attempt.totalCentavos)
            put("denominations", attempt.denominations)
        }
    )

    fun cashWithdrawalRecorded(withdrawal: CashWithdrawalEntity): String = encode(
        buildJsonObject {
            put("withdrawalId", withdrawal.id)
            put("folio", withdrawal.folio)
            put("amountCentavos", withdrawal.amountCentavos)
            put("reason", withdrawal.reason)
            put("authorizedByUserId", withdrawal.authorizedByUserId)
            put("authorizedByRole", withdrawal.authorizedByRole)
        }
    )

    fun shiftClosed(close: ShiftCloseEntity): String = encode(
        buildJsonObject {
            put("cashExpectedCentavos", close.expectedCashCentavos)
            put("countedCashCentavos", close.countedCashCentavos)
            put("differenceCentavos", close.differenceCentavos)
            put("approvedByUserId", close.approvedByUserId)
        }
    )

    private fun inventoryMovementPayload(movement: InventoryMovementEntity, product: ProductEntity, reason: String): String = encode(
        buildJsonObject {
            put("movementId", movement.id)
            put("productId", product.id)
            put("quantity", kotlin.math.abs(movement.quantityDelta))
            put("reason", reason)
        }
    )

    private fun linePayload(line: SaleLineEntity, product: ProductEntity?): JsonObject = buildJsonObject {
        put("lineId", line.id)
        put("lineType", line.lineType)
        if (line.productId != null) put("productId", line.productId) else put("productId", JsonNull)
        put("productName", line.productName)
        put("saleCategory", line.categoryName)
        put("quantity", line.quantity)
        put("unit", product?.unit ?: "PIECE")
        put("unitPriceCentavos", line.unitPriceCentavos)
        put("subtotalCentavos", line.subtotalCentavos)
        put("stockPolicy", line.stockPolicy)
        put("soldWhileUnavailable", product?.available == false)
        if (line.authorizedByOperatorId != null) put("authorizedByOperatorId", line.authorizedByOperatorId) else put("authorizedByOperatorId", JsonNull)
        val authorizedAt = line.authorizedAtEpochMillis
        if (authorizedAt != null) put("authorizedAt", Instant.ofEpochMilli(authorizedAt).toString()) else put("authorizedAt", JsonNull)
        if (line.unitCostCentavos != null) put("unitCostCentavos", line.unitCostCentavos) else put("unitCostCentavos", JsonNull)
        when {
            !line.sourceBarcode.isNullOrBlank() -> put("rawBarcode", line.sourceBarcode)
            product?.barcode?.isNotBlank() == true -> put("rawBarcode", product.barcode)
            else -> put("rawBarcode", JsonNull)
        }
    }

    private fun paymentPayload(sale: SaleEntity, payment: PaymentEntity): JsonObject = buildJsonObject {
        put("paymentId", payment.id)
        put("method", payment.method)
        put("amountCentavos", payment.amountCentavos)
        if (sale.paymentMethod == "CASH") {
            put("tenderedCentavos", sale.tenderedCentavos)
            put("changeCentavos", sale.changeCentavos)
        }
    }

    private fun discountPayload(discount: SaleDiscountEntity): JsonObject = buildJsonObject {
        put("amountCentavos", discount.amountCentavos)
        put("reason", discount.reason)
        put("authorizedByUserId", discount.authorizedByUserId)
        if (discount.mode != null) put("mode", discount.mode)
    }

    private fun encode(body: JsonObject): String = json.encodeToString(JsonObject.serializer(), body)
}
