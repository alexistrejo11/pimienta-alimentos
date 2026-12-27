package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleCancellationEntity
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleCancellationRules
import java.util.UUID

// Cancels only a cash sale from the active shift (same flow as Mobile's CancelCashSale).
// Controlled stock returns to inventory unless the site is stockless.
class DesktopCancelCashSale(
    private val runner: DesktopTransactionRunner,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(sale: Sale, authorizer: LocalUser, reason: String): Boolean {
        if (!SaleCancellationRules.canCancel(sale, authorizer, reason)) return false
        return runner.write {
            val stockless = catalogDao().currentPolicy().stockless()
            val operations = operationsDao()
            val liveShift = operations.activeShift() ?: return@write false
            if (liveShift.id != sale.shiftId) return@write false
            // The caller's sale may be stale; a repeated confirmation must not cancel twice.
            val storedSale = operations.findSaleById(sale.id) ?: return@write false
            if (storedSale.status == "CANCELLED") return@write false
            val lines = operations.listSaleLines(sale.id)
            val device = userAndDeviceDao().currentDevice() ?: return@write false
            val cancelledAt = clock()
            val eventId = newId()
            operations.updateSaleStatus(sale.id, "CANCELLED")
            val cancellation = SaleCancellationEntity(
                newId(),
                sale.id,
                sale.shiftId,
                reason.trim(),
                authorizer.id,
                authorizer.role,
                cancelledAt,
            )
            operations.insertSaleCancellation(cancellation)
            if (!stockless) {
                operations.insertInventoryMovements(
                    lines.filter { it.stockPolicy == "CONTROLLED" && it.productId != null }
                        .map { line ->
                            InventoryMovementEntity(newId(), sale.id, line.productId!!, line.quantity, cancelledAt, "SALE_CANCELLATION", eventId)
                        }
                )
            }
            enqueueOutbox(
                device, liveShift.siteId, liveShift.id, "SALE_CANCELLED", sale.id,
                DesktopOutboxPayloads.saleCancelled(storedSale, cancellation), cancelledAt, eventId,
            )
            true
        }
    }
}
