package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.PosApiUserMessages
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider

// Runs push+pull on the calling coroutine so the sync button can await a result (Mobile runForegroundSync).
suspend fun runForegroundSync(pipeline: DesktopSyncPipeline, provider: DesktopDatabaseProvider): String {
    val outcome = pipeline.run()
    val lastError = provider.transactionRunner(RuntimeMode.PRODUCTION).database.syncAndPrintDao().currentSyncState()?.lastError
    return formatForegroundSyncOutcome(outcome, lastError)
}

// Same messages as Mobile, with "caja" instead of "tablet".
internal fun formatForegroundSyncOutcome(outcome: DesktopSyncOutcome, lastError: String?): String = when (outcome) {
    DesktopSyncOutcome.SUCCESS -> "Sincronización completada."
    DesktopSyncOutcome.SKIPPED -> "Sincronización inactiva: la caja está en modo capacitación o no está configurada."
    DesktopSyncOutcome.RETRY -> lastError?.let { PosApiUserMessages.from(IllegalStateException(it)) }
        ?: "No se pudo sincronizar ahora. Revisa la red."
    DesktopSyncOutcome.FAILURE -> lastError?.let { PosApiUserMessages.from(IllegalStateException(it)) }
        ?: "No se pudo sincronizar. Vuelve a conectar la caja si el dispositivo fue revocado."
}
