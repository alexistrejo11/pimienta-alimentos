package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.data.local.toDomain
import io.github.alexistrejo.pimienta.pos.data.sync.OutboxPayloadBuilder
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawalRules
import io.github.alexistrejo.pimienta.pos.domain.Folios
import io.github.alexistrejo.pimienta.pos.domain.Shift
import java.util.UUID

// Persists an authorized cash safeguard withdrawal (sangría) with its print and sync work.
// Returns null when the PIN, role, shift or a repeated tap refuses it.
internal class RecordCashWithdrawal(
    private val store: PosLocalStore,
    private val authenticate: AuthenticateUser,
) {
    operator fun invoke(shift: Shift, amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal? {
        if (amountCentavos <= 0) return null
        val database = store.database
        val authorizer = database.userDao().find(authorizedById)?.toDomain() ?: return null
        if (!CashWithdrawalRules.canAuthorize(authorizer) || !authenticate(authorizedById, pin)) return null
        return database.runInTransaction<CashWithdrawalEntity?> {
            val operations = database.operationsDao()
            val liveShift = operations.activeShift() ?: return@runInTransaction null
            if (liveShift.id != shift.id) return@runInTransaction null
            val now = System.currentTimeMillis()
            val latest = operations.withdrawals(liveShift.id).firstOrNull()?.toDomain()
            if (CashWithdrawalRules.isRepeatedTap(latest, amountCentavos, authorizer.id, now)) return@runInTransaction null
            val device = operations.device() ?: return@runInTransaction null
            val id = UUID.randomUUID().toString()
            val folio = Folios.withdrawal(device.visibleCode, liveShift.id, device.nextEventSequence)
            val withdrawal = CashWithdrawalEntity(
                id, folio, liveShift.id, liveShift.cashierId, amountCentavos,
                CashWithdrawalRules.REASON_CASH_SAFEGUARD, authorizer.id, authorizer.role, now,
            )
            operations.insertWithdrawal(withdrawal)
            store.enqueueOutbox(
                operations, device, liveShift.siteId, liveShift.id, "CASH_WITHDRAWAL_RECORDED", id,
                OutboxPayloadBuilder.cashWithdrawalRecorded(withdrawal), withdrawal.createdAtEpochMillis
            )
            operations.insertPrintJob(store.pendingPrintJob(id, "CASH_WITHDRAWAL"))
            withdrawal
        }?.toDomain()
    }
}
