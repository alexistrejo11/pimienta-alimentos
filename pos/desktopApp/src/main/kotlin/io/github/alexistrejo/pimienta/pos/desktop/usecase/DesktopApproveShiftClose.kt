package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftCloseEntity
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseCalculator
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseRules
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

// Approves the latest count with a manager PIN, seals the shift and creates its durable print/sync work
// (same flow as Mobile's ApproveShiftClose).
class DesktopApproveShiftClose(
    private val runner: DesktopTransactionRunner,
    private val authenticate: DesktopAuthenticateUser,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        shift: Shift,
        attempt: CashCountAttempt,
        manager: LocalUser,
        pin: String,
        printTicket: Boolean = true,
    ): Result<Boolean> = runCatching {
        ShiftCloseRules.approverProblem(manager)?.let { throw IllegalArgumentException(it) }
        if (!authenticate(manager.id, pin)) throw IllegalArgumentException(ShiftCloseRules.wrongPinMessage(manager))
        val closed = runner.write {
            val operations = operationsDao()
            if (operations.activeShift()?.id != shift.id) return@write false
            val breakdown = shiftCloseBreakdown(shift.id, shift.openingCashCentavos)
            if (!breakdown.commercialMixIsConsistent() || !breakdown.lineMixIsConsistent()) return@write false
            val expected = breakdown.expectedCashCentavos
            val close = ShiftCloseEntity(
                newId(), shift.id, expected, attempt.totalCentavos,
                ShiftCloseCalculator.differenceCentavos(attempt.totalCentavos, expected), manager.id, clock(),
            )
            operations.insertShiftClose(close)
            operations.updateCashCountStatus(attempt.id, "APPROVED", null)
            operations.updateShiftStatus(shift.id, "CLOSED")
            val device = userAndDeviceDao().currentDevice()
            if (device != null) {
                enqueueOutbox(
                    device, shift.siteId, shift.id, "SHIFT_CLOSED", close.id,
                    DesktopOutboxPayloads.shiftClosed(close), close.approvedAtEpochMillis, eventId = newId(),
                )
            }
            if (printTicket) {
                syncAndPrintDao().insertPrintJob(pendingPrintJob(newId(), close.id, "SHIFT_CLOSE", clock()))
            }
            true
        }
        if (closed) true else throw IllegalStateException(ShiftCloseRules.SEAL_FAILED_MESSAGE)
    }.onFailure { if (it is CancellationException) throw it }
}
