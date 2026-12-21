package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftEntity
import io.github.alexistrejo.pimienta.pos.domain.Shift
import java.util.UUID

// Opens the single allowed shift and records a durable SHIFT_OPENED event (same flow as Mobile's OpenShift).
// Returns the already open shift when there is one, or null when the device is not set up (same as Mobile).
// The IMMEDIATE transaction serializes concurrent calls, so only one shift, event and sequence step is written.
class DesktopOpenShift(
    private val runner: DesktopTransactionRunner,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(userId: String, openingCashCentavos: Long): Shift? {
        return runner.write {
            operationsDao().activeShift()?.let { return@write it }
            val device = userAndDeviceDao().currentDevice() ?: return@write null
            val siteId = device.siteId ?: catalogDao().currentSite()?.id ?: return@write null
            val openedAt = clock()
            val shift = ShiftEntity(newId(), device.id, siteId, userId, openingCashCentavos, openedAt, "OPEN", 1)
            operationsDao().insertShift(shift)
            enqueueOutbox(
                device, siteId, shift.id, "SHIFT_OPENED", shift.id,
                DesktopOutboxPayloads.shiftOpened(shift), openedAt, eventId = newId(),
            )
            shift
        }?.toDomain()
    }
}
