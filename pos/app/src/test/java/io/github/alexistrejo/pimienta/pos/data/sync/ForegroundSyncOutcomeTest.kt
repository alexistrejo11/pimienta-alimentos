package io.github.alexistrejo.pimienta.pos.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

// Operator-facing text for the sync button, chosen from the pipeline outcome and the last stored error.
class ForegroundSyncOutcomeTest {

    @Test
    fun successIgnoresStoredErrorAndReportsCompletion() {
        assertEquals(
            "Sincronización completada.",
            formatForegroundSyncOutcome(PosSyncNowOutcome.SUCCESS, lastError = "stale error"),
        )
    }

    @Test
    fun skippedReportsInactiveSyncInTrainingOrUnconfiguredTablet() {
        assertEquals(
            "Sincronización inactiva: la tablet está en modo capacitación o no está configurada.",
            formatForegroundSyncOutcome(PosSyncNowOutcome.SKIPPED, lastError = null),
        )
    }

    @Test
    fun retryWithoutStoredErrorUsesNetworkHint() {
        assertEquals(
            "No se pudo sincronizar ahora. Revisa la red.",
            formatForegroundSyncOutcome(PosSyncNowOutcome.RETRY, lastError = null),
        )
    }

    @Test
    fun retryWithStoredErrorShowsMappedUserMessage() {
        val stored = "Unable to resolve host"
        assertEquals(
            PosApiUserMessages.from(IllegalStateException(stored)),
            formatForegroundSyncOutcome(PosSyncNowOutcome.RETRY, lastError = stored),
        )
    }

    @Test
    fun failureWithoutStoredErrorExplainsRevocation() {
        assertEquals(
            "No se pudo sincronizar. Vuelve a conectar la tablet si el dispositivo fue revocado.",
            formatForegroundSyncOutcome(PosSyncNowOutcome.FAILURE, lastError = null),
        )
    }

    @Test
    fun failureWithStoredErrorShowsMappedUserMessage() {
        val stored = "Unable to resolve host"
        assertEquals(
            PosApiUserMessages.from(IllegalStateException(stored)),
            formatForegroundSyncOutcome(PosSyncNowOutcome.FAILURE, lastError = stored),
        )
    }
}
