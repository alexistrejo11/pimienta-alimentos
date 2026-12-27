package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.sync.EventEnvelope
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.time.Instant

// Maps a stored outbox row to the wire envelope, preferring persisted device/site/shift metadata.
// Same code as Mobile PosSyncPipeline.toEnvelope; checked against the M1 envelope goldens.
internal fun OutboxEventEntity.toEnvelope(defaultDeviceId: String, defaultSiteId: String, json: Json): EventEnvelope {
    val payload = payloadJson?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        ?: buildJsonObject { put("aggregateId", aggregateId) }
    return EventEnvelope(
        id, type, schemaVersion, deviceId ?: defaultDeviceId, siteId ?: defaultSiteId, sequence,
        aggregateId, shiftId, Instant.ofEpochMilli(occurredAtEpochMillis).toString(), payload,
    )
}
