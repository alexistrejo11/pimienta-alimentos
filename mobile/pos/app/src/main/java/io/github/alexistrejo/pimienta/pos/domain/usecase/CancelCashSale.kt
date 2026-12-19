package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleCancellationEntity
import io.github.alexistrejo.pimienta.pos.data.sync.OutboxPayloadBuilder
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleCancellationRules
import java.util.UUID

// Cancels only a cash sale from the active shift. Admin-only; PIN already checked when opening Manager.
// Controlled stock returns to inventory unless the site is stockless.
internal class CancelCashSale(private val store: PosLocalStore) {
    operator fun invoke(sale: Sale, authorizer: LocalUser, reason: String): Boolean {
        if (!SaleCancellationRules.canCancel(sale, authorizer, reason)) return false
        val database = store.database
        val stockless = store.stockless()
        return database.runInTransaction<Boolean> {
            val operations = database.operationsDao()
            val liveShift = operations.activeShift() ?: return@runInTransaction false
            if (liveShift.id != sale.shiftId) return@runInTransaction false
            // The caller's sale may be stale; a repeated confirmation must not cancel twice.
            val storedSale = operations.sale(sale.id) ?: return@runInTransaction false
            if (storedSale.status == "CANCELLED") return@runInTransaction false
            val lines = operations.linesForSale(sale.id)
            val device = operations.device() ?: return@runInTransaction false
            val cancelledAt = System.currentTimeMillis()
            val eventId = UUID.randomUUID().toString()
            operations.markSaleCancelled(sale.id)
            val cancellation = SaleCancellationEntity(
                UUID.randomUUID().toString(),
                sale.id,
                sale.shiftId,
                reason.trim(),
                authorizer.id,
                authorizer.role,
                cancelledAt,
            )
            operations.insertCancellation(cancellation)
            if (!stockless) {
                operations.insertMovements(
                    lines.filter { it.stockPolicy == "CONTROLLED" && it.productId != null }
                        .map { line -> InventoryMovementEntity(UUID.randomUUID().toString(), sale.id, line.productId!!, line.quantity, cancelledAt, "SALE_CANCELLATION", eventId) }
                )
            }
            store.enqueueOutbox(
                operations, device, liveShift.siteId, liveShift.id, "SALE_CANCELLED", sale.id,
                OutboxPayloadBuilder.saleCancelled(storedSale, cancellation), cancelledAt, eventId
            )
            true
        }
    }
}
