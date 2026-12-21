package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseRules
import java.util.UUID

// Stores a cashier's blind count and keeps it available for Manager review (same flow as Mobile's SubmitCashCount).
class DesktopSubmitCashCount(
    private val runner: DesktopTransactionRunner,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt? {
        if (!ShiftCloseRules.isValidCount(totalCentavos)) return null
        return runner.write {
            val operations = operationsDao()
            if (operations.activeShift()?.id != shift.id) return@write null
            val attempt = CashCountAttemptEntity(
                newId(), shift.id, shift.cashierId, totalCentavos, denominations,
                "SUBMITTED", null, clock(),
            )
            operations.insertCashCountAttempt(attempt)
            val device = userAndDeviceDao().currentDevice() ?: return@write attempt
            enqueueOutbox(
                device, shift.siteId, shift.id, "CASH_COUNT_SUBMITTED", attempt.id,
                DesktopOutboxPayloads.cashCountSubmitted(attempt), attempt.createdAtEpochMillis, eventId = newId(),
            )
            attempt
        }?.toDomain()
    }
}

// Rejects a count with an audit note so the cashier can submit a new attempt (same flow as Mobile's RejectCashCount).
class DesktopRejectCashCount(private val runner: DesktopTransactionRunner) {
    suspend operator fun invoke(attemptId: String, note: String): Boolean {
        if (!ShiftCloseRules.isValidRejection(note)) return false
        runner.database.operationsDao().updateCashCountStatus(attemptId, "REJECTED", note.trim())
        return true
    }
}
