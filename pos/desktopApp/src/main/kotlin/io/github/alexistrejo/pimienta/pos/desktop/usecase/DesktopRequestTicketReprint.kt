package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import java.util.UUID

// Queues reprints from durable ticket data. A reprint is a duplicate, never a new sale
// (same flow as Mobile's RequestTicketReprint).
class DesktopRequestTicketReprint(
    private val runner: DesktopTransactionRunner,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    // Queues a duplicate of any stored document (sale, withdrawal, Corte Z).
    suspend operator fun invoke(documentId: String, documentType: String = "SALE") {
        runner.database.syncAndPrintDao().insertPrintJob(
            pendingPrintJob(newId(), documentId, documentType, clock(), duplicate = true),
        )
    }

    // Queues a duplicate of the newest ticket in the open shift. Returns its folio, or null when the shift has no sales.
    suspend fun latestTicket(): String? {
        val operations = runner.database.operationsDao()
        val shift = operations.activeShift() ?: return null
        val sale = operations.listSalesByShift(shift.id).firstOrNull() ?: return null
        invoke(sale.id)
        return sale.folio
    }
}
