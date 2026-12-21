package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawalRules
import io.github.alexistrejo.pimienta.pos.domain.Folios
import io.github.alexistrejo.pimienta.pos.domain.Shift
import java.util.UUID

// Persists an authorized cash safeguard withdrawal (sangría) with its print and sync work
// (same flow as Mobile's RecordCashWithdrawal). Returns null when PIN, role, shift or repeated tap refuses it.
class DesktopRecordCashWithdrawal(
    private val runner: DesktopTransactionRunner,
    private val authenticate: DesktopAuthenticateUser,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(
        shift: Shift,
        amountCentavos: Long,
        authorizedById: String,
        pin: String,
    ): CashWithdrawal? {
        if (amountCentavos <= 0) return null
        val authorizer = runner.database.userAndDeviceDao().findUserById(authorizedById)?.toDomain() ?: return null
        if (!CashWithdrawalRules.canAuthorize(authorizer) || !authenticate(authorizedById, pin)) return null
        return runner.write {
            val operations = operationsDao()
            val liveShift = operations.activeShift() ?: return@write null
            if (liveShift.id != shift.id) return@write null
            val now = clock()
            val latest = operations.listCashWithdrawals(liveShift.id).firstOrNull()?.toDomain()
            if (CashWithdrawalRules.isRepeatedTap(latest, amountCentavos, authorizer.id, now)) return@write null
            val device = userAndDeviceDao().currentDevice() ?: return@write null
            val id = newId()
            val folio = Folios.withdrawal(device.visibleCode, liveShift.id, device.nextEventSequence)
            val withdrawal = CashWithdrawalEntity(
                id, folio, liveShift.id, liveShift.cashierId, amountCentavos,
                CashWithdrawalRules.REASON_CASH_SAFEGUARD, authorizer.id, authorizer.role, now,
            )
            operations.insertCashWithdrawal(withdrawal)
            enqueueOutbox(
                device, liveShift.siteId, liveShift.id, "CASH_WITHDRAWAL_RECORDED", id,
                DesktopOutboxPayloads.cashWithdrawalRecorded(withdrawal), withdrawal.createdAtEpochMillis, eventId = newId(),
            )
            syncAndPrintDao().insertPrintJob(pendingPrintJob(newId(), id, "CASH_WITHDRAWAL", clock()))
            withdrawal
        }?.toDomain()
    }
}
