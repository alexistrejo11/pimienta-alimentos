package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.data.sync.OutboxPayloadBuilder
import io.github.alexistrejo.pimienta.pos.domain.InventoryMovementKind
import io.github.alexistrejo.pimienta.pos.domain.InventoryMovementRules
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Shift
import java.util.UUID

// Persists a local waste (merma) or restock (reposición) movement on the active shift with its outbox event.
internal class RecordInventoryMovement(private val store: PosLocalStore) {
    operator fun invoke(shift: Shift, product: Product, quantity: Int, kind: InventoryMovementKind, reason: String): Boolean {
        if (!InventoryMovementRules.isValid(quantity, reason)) return false
        val database = store.database
        return database.runInTransaction<Boolean> {
            val operations = database.operationsDao()
            val liveShift = operations.activeShift() ?: return@runInTransaction false
            if (liveShift.id != shift.id) return@runInTransaction false
            val device = operations.device() ?: return@runInTransaction false
            val storedProduct = database.productDao().findById(product.id) ?: return@runInTransaction false
            val movementId = UUID.randomUUID().toString()
            val eventId = UUID.randomUUID().toString()
            val createdAt = System.currentTimeMillis()
            val movement = InventoryMovementEntity(movementId, movementId, product.id, kind.quantityDelta(quantity), createdAt, kind.code, eventId)
            operations.insertMovements(listOf(movement))
            val payload = when (kind) {
                InventoryMovementKind.WASTE -> OutboxPayloadBuilder.wasteRecorded(movement, storedProduct, reason.trim())
                InventoryMovementKind.RESTOCK -> OutboxPayloadBuilder.restockRecorded(movement, storedProduct, reason.trim())
            }
            store.enqueueOutbox(operations, device, liveShift.siteId, liveShift.id, kind.eventType, movementId, payload, createdAt, eventId)
            true
        }
    }
}
