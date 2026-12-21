package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.domain.InventoryMovementKind
import io.github.alexistrejo.pimienta.pos.domain.InventoryMovementRules
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Shift
import java.util.UUID

// Persists a local waste (merma) or restock (reposición) movement on the active shift with its outbox event
// (same flow as Mobile's RecordInventoryMovement).
class DesktopRecordInventoryMovement(
    private val runner: DesktopTransactionRunner,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        shift: Shift,
        product: Product,
        quantity: Int,
        kind: InventoryMovementKind,
        reason: String,
    ): Boolean {
        if (!InventoryMovementRules.isValid(quantity, reason)) return false
        return runner.write {
            val operations = operationsDao()
            val liveShift = operations.activeShift() ?: return@write false
            if (liveShift.id != shift.id) return@write false
            val device = userAndDeviceDao().currentDevice() ?: return@write false
            val storedProduct = catalogDao().findProductById(product.id) ?: return@write false
            val movementId = newId()
            val eventId = newId()
            val createdAt = clock()
            val movement = InventoryMovementEntity(
                movementId, movementId, product.id, kind.quantityDelta(quantity), createdAt, kind.code, eventId,
            )
            operations.insertInventoryMovements(listOf(movement))
            val payload = when (kind) {
                InventoryMovementKind.WASTE -> DesktopOutboxPayloads.wasteRecorded(movement, storedProduct, reason.trim())
                InventoryMovementKind.RESTOCK -> DesktopOutboxPayloads.restockRecorded(movement, storedProduct, reason.trim())
            }
            enqueueOutbox(device, liveShift.siteId, liveShift.id, kind.eventType, movementId, payload, createdAt, eventId)
            true
        }
    }
}
