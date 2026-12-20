package io.github.alexistrejo.pimienta.pos.data.sync

import android.content.Context
import io.github.alexistrejo.pimienta.pos.app.posDatabaseProvider
import io.github.alexistrejo.pimienta.pos.data.local.PosDatabaseProvider
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode

// Runs push+pull on the calling coroutine so the sync button can await a result.
suspend fun runForegroundSync(context: Context): String =
    runForegroundSync(PosSyncPipeline(context), context.posDatabaseProvider())

// Takes its collaborators explicitly, but is not runnable on JVM yet: PosDatabaseProvider and the
// Android constructors of PosSyncPipeline still depend on Android types.
suspend fun runForegroundSync(pipeline: PosSyncPipeline, provider: PosDatabaseProvider): String {
    val outcome = pipeline.run()
    val lastError = provider.database(RuntimeMode.PRODUCTION).syncDao().state()?.lastError
    return formatForegroundSyncOutcome(outcome, lastError)
}

internal fun formatForegroundSyncOutcome(outcome: PosSyncNowOutcome, lastError: String?): String = when (outcome) {
    PosSyncNowOutcome.SUCCESS -> "Sincronización completada."
    PosSyncNowOutcome.SKIPPED -> "Sincronización inactiva: la tablet está en modo capacitación o no está configurada."
    PosSyncNowOutcome.RETRY -> lastError?.let { PosApiUserMessages.from(IllegalStateException(it)) }
        ?: "No se pudo sincronizar ahora. Revisa la red."
    PosSyncNowOutcome.FAILURE -> lastError?.let { PosApiUserMessages.from(IllegalStateException(it)) }
        ?: "No se pudo sincronizar. Vuelve a conectar la tablet si el dispositivo fue revocado."
}
