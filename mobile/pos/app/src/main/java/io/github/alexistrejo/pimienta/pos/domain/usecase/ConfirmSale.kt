package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.data.local.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PaymentEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleDiscountEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.data.local.toDomain
import io.github.alexistrejo.pimienta.pos.data.sync.OutboxPayloadBuilder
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
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.shouldQueueAutomaticSaleTicket
import java.util.UUID

// Confirms a sale as one local transaction: sale, lines, payment, discount, stock movements,
// SALE_CONFIRMED outbox row and its print job. Validation runs before anything is written.
internal class ConfirmSale(
    private val store: PosLocalStore,
    private val localSettings: LocalSettings,
) {
    operator fun invoke(
        shift: Shift,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft? = null,
    ): Result<Sale> {
        val database = store.database
        val productDao = database.productDao()
        SaleConfirmationRules.validateLines(
            lines = lines,
            findProduct = { id -> productDao.findById(id)?.toDomain() },
            allowOpenProducts = store.allowOpenProducts(),
            openAmountCategories = store.openAmountCategories().toSet(),
        ).onFailure { return Result.failure(it) }
        val gross = SaleCalculator.grossCentavos(lines)
        val costedLines = lines.map { line -> line.withSaleCost() }
        val discountCentavos = SaleConfirmationRules.resolveDiscount(discount, costedLines)
            .getOrElse { return Result.failure(it) }
        val amounts = SaleConfirmationRules.amounts(gross, discountCentavos, method, tenderedCentavos)
            .getOrElse { return Result.failure(it) }
        val stockless = store.stockless()
        val sale = database.runInTransaction<SaleEntity?> {
            val operations = database.operationsDao()
            val liveShift = operations.activeShift() ?: return@runInTransaction null
            if (liveShift.id != shift.id) return@runInTransaction null
            val device = operations.device() ?: return@runInTransaction null
            val saleId = UUID.randomUUID().toString()
            val eventId = UUID.randomUUID().toString()
            val confirmedAt = System.currentTimeMillis()
            val folio = Folios.sale(device.visibleCode, liveShift.id, liveShift.nextFolioNumber)
            val sale = SaleEntity(
                saleId, folio, liveShift.id, liveShift.cashierId, amounts.grossCentavos, amounts.discountCentavos,
                amounts.totalCentavos, method.name, amounts.tenderedCentavos, amounts.changeCentavos, confirmedAt,
            )
            operations.insertSale(sale)
            val discountEntity = discount?.let {
                SaleDiscountEntity(
                    UUID.randomUUID().toString(), saleId, amounts.discountCentavos, it.reason.trim(),
                    it.authorizedBy.id, it.authorizedBy.role, confirmedAt, it.mode.name,
                )
            }
            discountEntity?.let { operations.insertDiscount(it) }
            val saleLines = costedLines.map { line ->
                SaleLineEntity(
                    UUID.randomUUID().toString(),
                    saleId,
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
            operations.insertLines(saleLines)
            val payment = PaymentEntity(UUID.randomUUID().toString(), saleId, method.name, amounts.totalCentavos)
            operations.insertPayment(payment)
            if (!stockless) {
                val controlledLines = lines.filter { it.lineType == SaleLineType.CATALOG && it.stockPolicy == "CONTROLLED" && it.productId != null }
                operations.insertMovements(
                    controlledLines.map { line ->
                        InventoryMovementEntity(UUID.randomUUID().toString(), saleId, line.productId!!, -line.quantity, confirmedAt, syncEventId = eventId)
                    }
                )
            }
            val products = lines.mapNotNull { line -> line.productId?.let { productDao.findById(it) } }.associateBy { it.id }
            store.enqueueOutbox(
                operations, device, liveShift.siteId, liveShift.id, "SALE_CONFIRMED", saleId,
                OutboxPayloadBuilder.saleConfirmed(sale, saleLines, payment, discountEntity, products), confirmedAt, eventId
            )
            when {
                SaleTicketPolicy.shouldQueueAutomaticSaleTicket(
                    localSettings.kitchenTicketPrintFilterEnabled(),
                    lines,
                    products,
                ) -> operations.insertPrintJob(store.pendingPrintJob(saleId, "SALE", createdAt = confirmedAt))
                method == PaymentMethod.CASH ->
                    operations.insertPrintJob(store.pendingPrintJob(saleId, "DRAWER_KICK", createdAt = confirmedAt))
            }
            operations.updateFolioNumber(liveShift.id, liveShift.nextFolioNumber + 1)
            sale
        }
        return if (sale != null) Result.success(sale.toDomain())
        else Result.failure(IllegalStateException("El turno ya no está activo en esta tablet."))
    }

    // Copies the catalog cost onto a sale line. Open and pending lines stay without a cost.
    private fun CartLine.withSaleCost(): CartLine {
        val catalogProductId = productId
        if (lineType != SaleLineType.CATALOG || catalogProductId == null) {
            return copy(unitCostCentavos = null)
        }
        val product = store.database.productDao().findById(catalogProductId) ?: return copy(unitCostCentavos = null)
        return copy(unitCostCentavos = Money.fromInput(product.cost))
    }
}
