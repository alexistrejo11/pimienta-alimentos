package io.github.alexistrejo.pimienta.pos.domain.usecase

// Queues reprints from durable ticket data. A reprint is a duplicate, never a new sale.
internal class RequestTicketReprint(private val store: PosLocalStore) {
    // Queues a duplicate of any stored document (sale, withdrawal, Corte Z).
    operator fun invoke(documentId: String, documentType: String = "SALE") {
        store.database.operationsDao().insertPrintJob(store.pendingPrintJob(documentId, documentType, duplicate = true))
    }

    // Queues a duplicate of the newest ticket in the open shift. Returns its folio, or null when the shift has no sales.
    fun latestTicket(): String? {
        val operations = store.database.operationsDao()
        val shift = operations.activeShift() ?: return null
        val sale = operations.salesForShift(shift.id).firstOrNull() ?: return null
        invoke(sale.id)
        return sale.folio
    }
}
