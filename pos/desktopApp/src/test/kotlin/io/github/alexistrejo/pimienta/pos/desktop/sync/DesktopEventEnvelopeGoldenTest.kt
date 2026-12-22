package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApiFactory
import io.github.alexistrejo.pimienta.pos.data.sync.EventsRequest
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// Compares the Desktop events request byte for byte with Mobile's M1 envelope goldens (same inputs).
class DesktopEventEnvelopeGoldenTest {
    private val goldenDir = File("../app/src/test/resources/golden/outbox")
    private val shiftId = "00000000-0000-4000-8000-00000000a001"
    private val saleId = "00000000-0000-4000-8000-00000000b001"
    private val openedAt = 1_766_340_000_000L
    private val confirmedAt = 1_766_343_600_123L

    @Test
    fun envelopeWithStoredMetadata() = assertGolden("envelope_stored_metadata", encodeEvents(storedEvent()))

    @Test
    fun envelopeLegacyRowUsesDefaults() = assertGolden("envelope_legacy_row", encodeEvents(legacyEvent()))

    @Test
    fun envelopeBatchKeepsOrder() = assertGolden("envelope_batch", encodeEvents(storedEvent(), legacyEvent()))

    private fun storedEvent() = OutboxEventEntity(
        id = "00000000-0000-4000-8000-00000000e001",
        sequence = 17,
        type = "SHIFT_OPENED",
        aggregateId = shiftId,
        status = "PENDING",
        createdAtEpochMillis = openedAt,
        schemaVersion = 1,
        deviceId = "device-fixture-01",
        siteId = "site-fixture-01",
        shiftId = shiftId,
        occurredAtEpochMillis = openedAt + 7,
        payloadJson = """{"shiftId":"$shiftId","cashierOperatorId":"operator-7","openingCashCentavos":50000}""",
    )

    private fun legacyEvent() = OutboxEventEntity(
        id = "00000000-0000-4000-8000-00000000e002",
        sequence = 18,
        type = "SALE_CONFIRMED",
        aggregateId = saleId,
        status = "FAILED",
        createdAtEpochMillis = confirmedAt,
    )

    // Encodes rows exactly as DesktopSyncPipeline sends them through Retrofit.
    private fun encodeEvents(vararg events: OutboxEventEntity): String {
        val json = DeviceApiFactory.json()
        val request = EventsRequest(events.map { it.toEnvelope("device-default", "site-default", json) })
        return json.encodeToString(EventsRequest.serializer(), request)
    }

    private fun assertGolden(name: String, actual: String) {
        val golden = goldenDir.resolve("$name.json")
        assertTrue("Missing M1 golden ${golden.path}", golden.isFile)
        assertEquals("Desktop protocol drift against golden/outbox/$name.json", golden.readText(Charsets.UTF_8), "$actual\n")
    }
}
