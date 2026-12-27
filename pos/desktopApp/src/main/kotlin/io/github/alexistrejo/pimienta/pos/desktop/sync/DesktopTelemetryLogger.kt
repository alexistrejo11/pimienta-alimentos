package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.TelemetryEventEntity
import java.util.UUID

private const val MAX_TELEMETRY_EVENTS = 200

// Stores safe, bounded diagnostics in the production database, same rules as Mobile PosTelemetryLogger.
class DesktopTelemetryLogger(
    private val database: DesktopPosDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    // Adds one diagnostic event and removes the oldest excess entries.
    suspend fun record(level: String, eventType: String, message: String, stack: String? = null, traceId: String? = null) {
        val at = now()
        database.syncAndPrintDao().insertTelemetryEvent(
            TelemetryEventEntity(
                id = UUID.randomUUID().toString(),
                eventType = clean(eventType, 40),
                level = normalizeLevel(level),
                message = clean(message, 2000),
                stack = stack?.let { clean(it, 12000) },
                occurredAtEpochMillis = at,
                createdAtEpochMillis = at,
                traceId = traceId?.let { clean(it, 120) },
            ),
        )
        database.syncAndPrintDao().trimTelemetry(MAX_TELEMETRY_EVENTS)
    }

    private fun normalizeLevel(level: String): String = when (level.uppercase()) {
        "ERROR", "WARN", "INFO" -> level.uppercase()
        else -> "INFO"
    }

    private fun clean(value: String, max: Int): String {
        val singleLine = value.replace('\n', ' ').replace('\r', ' ').trim()
        return singleLine.take(max)
    }
}
