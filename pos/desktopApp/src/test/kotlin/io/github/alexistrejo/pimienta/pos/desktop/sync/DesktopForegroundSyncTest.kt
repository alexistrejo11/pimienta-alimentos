package io.github.alexistrejo.pimienta.pos.desktop.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopForegroundSyncTest {

    @Test
    fun messagesMatchMobileWithCajaWording() {
        assertEquals("Sincronización completada.", formatForegroundSyncOutcome(DesktopSyncOutcome.SUCCESS, "ignored"))
        assertEquals(
            "Sincronización inactiva: la caja está en modo capacitación o no está configurada.",
            formatForegroundSyncOutcome(DesktopSyncOutcome.SKIPPED, null),
        )
        assertEquals("No se pudo sincronizar ahora. Revisa la red.", formatForegroundSyncOutcome(DesktopSyncOutcome.RETRY, null))
        assertEquals(
            "No se pudo sincronizar. Vuelve a conectar la caja si el dispositivo fue revocado.",
            formatForegroundSyncOutcome(DesktopSyncOutcome.FAILURE, null),
        )
    }
}
