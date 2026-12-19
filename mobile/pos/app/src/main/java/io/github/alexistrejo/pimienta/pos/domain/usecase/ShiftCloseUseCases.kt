package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ShiftCloseEntity
import io.github.alexistrejo.pimienta.pos.data.local.toDomain
import io.github.alexistrejo.pimienta.pos.data.sync.OutboxPayloadBuilder
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseCalculator
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseRules
import java.util.UUID

// Stores a cashier's blind count and keeps it available for Manager review.
internal class SubmitCashCount(private val store: PosLocalStore) {
    operator fun invoke(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt? {
        if (!ShiftCloseRules.isValidCount(totalCentavos)) return null
        val database = store.database
        return database.runInTransaction<CashCountAttemptEntity?> {
            val operations = database.operationsDao()
            if (operations.activeShift()?.id != shift.id) return@runInTransaction null
            val attempt = CashCountAttemptEntity(
                UUID.randomUUID().toString(), shift.id, shift.cashierId, totalCentavos, denominations,
                "SUBMITTED", null, System.currentTimeMillis(),
            )
            operations.insertCashCountAttempt(attempt)
            val device = operations.device() ?: return@runInTransaction attempt
            store.enqueueOutbox(
                operations, device, shift.siteId, shift.id, "CASH_COUNT_SUBMITTED", attempt.id,
                OutboxPayloadBuilder.cashCountSubmitted(attempt), attempt.createdAtEpochMillis
            )
            attempt
        }?.toDomain()
    }
}

// Rejects a count with an audit note so the cashier can submit a new attempt.
internal class RejectCashCount(private val store: PosLocalStore) {
    operator fun invoke(attemptId: String, note: String): Boolean {
        if (!ShiftCloseRules.isValidRejection(note)) return false
        store.database.operationsDao().updateCashCountStatus(attemptId, "REJECTED", note.trim())
        return true
    }
}

// Approves the latest count with a manager PIN, seals the shift and creates its durable print/sync work.
internal class ApproveShiftClose(
    private val store: PosLocalStore,
    private val authenticate: AuthenticateUser,
) {
    operator fun invoke(
        shift: Shift,
        attempt: CashCountAttempt,
        manager: LocalUser,
        pin: String,
        printTicket: Boolean = true,
    ): Result<Boolean> = runCatching {
        ShiftCloseRules.approverProblem(manager)?.let { throw IllegalArgumentException(it) }
        if (!authenticate(manager.id, pin)) throw IllegalArgumentException(ShiftCloseRules.wrongPinMessage(manager))
        val database = store.database
        val closed = database.runInTransaction<Boolean> {
            val operations = database.operationsDao()
            if (operations.activeShift()?.id != shift.id) return@runInTransaction false
            val breakdown = store.shiftCloseBreakdown(shift.id, shift.openingCashCentavos)
            if (!breakdown.commercialMixIsConsistent() || !breakdown.lineMixIsConsistent()) return@runInTransaction false
            val expected = breakdown.expectedCashCentavos
            val close = ShiftCloseEntity(
                UUID.randomUUID().toString(), shift.id, expected, attempt.totalCentavos,
                ShiftCloseCalculator.differenceCentavos(attempt.totalCentavos, expected), manager.id, System.currentTimeMillis(),
            )
            operations.insertShiftClose(close)
            operations.updateCashCountStatus(attempt.id, "APPROVED", null)
            operations.updateShiftStatus(shift.id, "CLOSED")
            val device = operations.device()
            if (device != null) {
                store.enqueueOutbox(
                    operations, device, shift.siteId, shift.id, "SHIFT_CLOSED", close.id,
                    OutboxPayloadBuilder.shiftClosed(close), close.approvedAtEpochMillis
                )
            }
            if (printTicket) {
                operations.insertPrintJob(store.pendingPrintJob(close.id, "SHIFT_CLOSE"))
            }
            true
        }
        if (closed) true else throw IllegalStateException(ShiftCloseRules.SEAL_FAILED_MESSAGE)
    }
}
