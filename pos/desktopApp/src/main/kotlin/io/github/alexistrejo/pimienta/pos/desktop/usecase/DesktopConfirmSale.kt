package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PaymentEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleDiscountEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.Folios
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleCalculator
import io.github.alexistrejo.pimienta.pos.domain.SaleConfirmationRules
import io.github.alexistrejo.pimienta.pos.domain.SaleDiscountDraft
import io.github.alexistrejo.pimienta.pos.domain.SaleLineType
import io.github.alexistrejo.pimienta.pos.domain.SaleTicketPolicy
import java.util.UUID

// Confirms a sale as one local transaction: sale, lines, payment, discount, stock movements,
// SALE_CONFIRMED outbox row, print job, folio and event sequence (same writes as Mobile's ConfirmSale).
//
// Idempotency: the caller creates one operationId (canonical UUID) per checkout attempt and reuses it on
// every retry. It becomes the sale id, so the primary key makes a second sale impossible, a retry returns
// the already confirmed sale, and findConfirmed recovers the result after an unknown (cancelled) outcome.
class DesktopConfirmSale(
    private val runner: DesktopTransactionRunner,
    private val localSettings: LocalSettings,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        operationId: String,
        shiftId: String,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft? = null,
    ): Result<Sale> {
        if (!isCanonicalUuid(operationId)) {
            return Result.failure(IllegalArgumentException(INVALID_OPERATION_MESSAGE))
        }
        val kitchenTicketFilterEnabled = localSettings.kitchenTicketPrintFilterEnabled()
        val outcome = runner.write {
            confirm(operationId, shiftId, lines, method, tenderedCentavos, discount, kitchenTicketFilterEnabled)
        }
        return when (outcome) {
            is Outcome.Confirmed -> Result.success(outcome.sale.toDomain())
            is Outcome.Rejected -> Result.failure(outcome.error)
        }
    }

    // Returns the sale already committed for this operation, or null when it never committed.
    suspend fun findConfirmed(operationId: String): Sale? =
        runner.database.operationsDao().findSaleById(operationId)?.toDomain()

    // Result of the transactional block; rejections return before anything is written.
    private sealed interface Outcome {
        data class Confirmed(val sale: SaleEntity) : Outcome
        data class Rejected(val error: Throwable) : Outcome
    }

    private suspend fun DesktopPosDatabase.confirm(
        operationId: String,
        shiftId: String,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft?,
        kitchenTicketFilterEnabled: Boolean,
    ): Outcome {
        val operations = operationsDao()
        operations.findSaleById(operationId)?.let { existing ->
            return if (isSameOperation(existing, shiftId, lines, method)) {
                Outcome.Confirmed(existing)
            } else {
                Outcome.Rejected(IllegalStateException(OPERATION_REUSED_MESSAGE))
            }
        }

        // Same order as Mobile: cart, discount and payment errors win over an inactive shift.
        val policy = catalogDao().currentPolicy()
        val products: Map<String, ProductEntity> = lines.mapNotNull { it.productId }.distinct()
            .mapNotNull { catalogDao().findProductById(it) }
            .associateBy { it.id }
        SaleConfirmationRules.validateLines(
            lines = lines,
            findProduct = { id -> products[id]?.toDomain() },
            allowOpenProducts = policy.allowOpenProducts(),
            openAmountCategories = policy.openAmountCategories().toSet(),
        ).onFailure { return Outcome.Rejected(it) }
        val gross = SaleCalculator.grossCentavos(lines)
        val costedLines = lines.map { it.withSaleCost(products) }
        val discountCentavos = SaleConfirmationRules.resolveDiscount(discount, costedLines)
            .getOrElse { return Outcome.Rejected(it) }
        val amounts = SaleConfirmationRules.amounts(gross, discountCentavos, method, tenderedCentavos)
            .getOrElse { return Outcome.Rejected(it) }

        val liveShift = operations.activeShift()
        if (liveShift == null || liveShift.id != shiftId) {
            return Outcome.Rejected(IllegalStateException(SHIFT_INACTIVE_MESSAGE))
        }
        val device = userAndDeviceDao().currentDevice()
            ?: return Outcome.Rejected(IllegalStateException(SHIFT_INACTIVE_MESSAGE))

        val eventId = newId()
        val confirmedAt = clock()
        val folio = Folios.sale(device.visibleCode, liveShift.id, liveShift.nextFolioNumber)
        val sale = SaleEntity(
            operationId, folio, liveShift.id, liveShift.cashierId, amounts.grossCentavos, amounts.discountCentavos,
            amounts.totalCentavos, method.name, amounts.tenderedCentavos, amounts.changeCentavos, confirmedAt,
        )
        operations.insertSale(sale)
        val discountEntity = discount?.let {
            SaleDiscountEntity(
                newId(), operationId, amounts.discountCentavos, it.reason.trim(),
                it.authorizedBy.id, it.authorizedBy.role, confirmedAt, it.mode.name,
            )
        }
        discountEntity?.let { operations.insertSaleDiscount(it) }
        val saleLines = costedLines.map { line ->
            SaleLineEntity(
                newId(),
                operationId,
                line.productId,
                line.name,
                line.category,
                line.quantity,
                line.unitPriceCentavos,
                line.subtotalCentavos,
                line.stockPolicy,
                line.lineType.name,
                line.sourceBarcode,
                line.authorizedByUserId?.toLongOrNull() ?: line.authorizedByOperatorId,
                line.authorizedAtEpochMillis,
                line.unitCostCentavos,
            )
        }
        operations.insertSaleLines(saleLines)
        val payment = PaymentEntity(newId(), operationId, method.name, amounts.totalCentavos)
        operations.insertPayment(payment)
        if (!policy.stockless()) {
            // Controlled stock is deducted after the sale, including below zero (SaleConfirmationRules).
            // Like Mobile, the product row is not edited: current stock = centralStock + pending movements.
            val controlledLines = lines.filter {
                it.lineType == SaleLineType.CATALOG && it.stockPolicy == "CONTROLLED" && it.productId != null
            }
            operations.insertInventoryMovements(
                controlledLines.map { line ->
                    InventoryMovementEntity(newId(), operationId, line.productId!!, -line.quantity, confirmedAt, syncEventId = eventId)
                }
            )
        }
        enqueueOutbox(
            device, liveShift.siteId, liveShift.id, "SALE_CONFIRMED", operationId,
            DesktopOutboxPayloads.saleConfirmed(sale, saleLines, payment, discountEntity, products), confirmedAt, eventId,
        )
        when {
            SaleTicketPolicy.shouldQueueAutomaticSaleTicket(
                kitchenTicketFilterEnabled,
                lines,
                products.mapValues { it.value.toDomain() },
            ) -> syncAndPrintDao().insertPrintJob(pendingPrintJob(newId(), operationId, "SALE", confirmedAt))
            method == PaymentMethod.CASH ->
                syncAndPrintDao().insertPrintJob(pendingPrintJob(newId(), operationId, "DRAWER_KICK", confirmedAt))
        }
        operations.updateShiftNextFolio(liveShift.id, liveShift.nextFolioNumber + 1)
        return Outcome.Confirmed(sale)
    }

    // A retry must describe the same checkout; reusing the id for a different sale is rejected.
    private fun isSameOperation(existing: SaleEntity, shiftId: String, lines: List<CartLine>, method: PaymentMethod): Boolean =
        existing.shiftId == shiftId &&
            existing.paymentMethod == method.name &&
            existing.grossCentavos == SaleCalculator.grossCentavos(lines)

    // Copies the catalog cost onto a sale line. Open and pending lines stay without a cost (same as Mobile).
    private fun CartLine.withSaleCost(products: Map<String, ProductEntity>): CartLine {
        val catalogProductId = productId
        if (lineType != SaleLineType.CATALOG || catalogProductId == null) {
            return copy(unitCostCentavos = null)
        }
        val product = products[catalogProductId] ?: return copy(unitCostCentavos = null)
        return copy(unitCostCentavos = Money.fromInput(product.cost))
    }

    private fun isCanonicalUuid(value: String): Boolean =
        runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

    companion object {
        const val SHIFT_INACTIVE_MESSAGE = "El turno ya no está activo en esta caja."
        const val OPERATION_REUSED_MESSAGE = "El identificador de operación ya se usó para otra venta."
        const val INVALID_OPERATION_MESSAGE = "El identificador de operación no es válido."
    }
}
