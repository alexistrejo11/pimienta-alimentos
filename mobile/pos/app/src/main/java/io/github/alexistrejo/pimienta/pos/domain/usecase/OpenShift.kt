package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.entity.ShiftEntity
import io.github.alexistrejo.pimienta.pos.data.local.toDomain
import io.github.alexistrejo.pimienta.pos.data.sync.OutboxPayloadBuilder
import io.github.alexistrejo.pimienta.pos.domain.Shift
import java.util.UUID

// Opens the single allowed shift and records a durable SHIFT_OPENED sync event.
// Returns the already open shift when there is one, or null when the device is not set up.
internal class OpenShift(private val store: PosLocalStore) {
    operator fun invoke(userId: String, openingCashCentavos: Long): Shift? {
        val database = store.database
        return database.runInTransaction<ShiftEntity?> {
            val operations = database.operationsDao()
            operations.activeShift()?.let { return@runInTransaction it }
            val device = operations.device() ?: return@runInTransaction null
            val siteId = device.siteId ?: database.siteDao().current()?.id ?: return@runInTransaction null
            val openedAt = System.currentTimeMillis()
            val shift = ShiftEntity(UUID.randomUUID().toString(), device.id, siteId, userId, openingCashCentavos, openedAt, "OPEN", 1)
            operations.insertShift(shift)
            store.enqueueOutbox(operations, device, siteId, shift.id, "SHIFT_OPENED", shift.id, OutboxPayloadBuilder.shiftOpened(shift), openedAt)
            shift
        }?.toDomain()
    }
}
