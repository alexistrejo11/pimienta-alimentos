package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PrintJobEntity
import kotlinx.serialization.json.Json

// Desktop counterpart of Mobile's PosLocalStore helpers. Every function runs on the database passed as
// receiver, which inside DesktopTransactionRunner.write is the runner's own database.

// Reads the locally cached open-amount categories; malformed JSON means none, as on Mobile.
internal fun PosPolicyEntity?.openAmountCategories(): List<String> = this?.let {
    runCatching { Json.decodeFromString<List<String>>(it.openAmountCategoriesJson) }.getOrDefault(emptyList())
} ?: emptyList()

internal fun PosPolicyEntity?.allowOpenProducts(): Boolean = this?.allowOpenProducts == true

// HQ flag: sales must not write local inventory movements.
internal fun PosPolicyEntity?.stockless(): Boolean = this?.stockless == true

// Persists one outbox row with envelope metadata and advances the device sequence in the same transaction.
internal suspend fun DesktopPosDatabase.enqueueOutbox(
    device: DeviceEntity,
    siteId: String,
    shiftId: String,
    type: String,
    aggregateId: String,
    payloadJson: String,
    occurredAt: Long,
    eventId: String,
) {
    syncAndPrintDao().insertOutboxEvent(
        OutboxEventEntity(
            eventId, device.nextEventSequence, type, aggregateId, "PENDING", occurredAt,
            schemaVersion = 1, deviceId = device.id, siteId = siteId, shiftId = shiftId,
            occurredAtEpochMillis = occurredAt, payloadJson = payloadJson,
        )
    )
    userAndDeviceDao().updateNextEventSequence(device.id, device.nextEventSequence + 1)
}

// New pending print request for a sale, withdrawal, Corte Z, drawer kick or reprint; X5 delivers it after commit.
internal fun pendingPrintJob(
    id: String,
    documentId: String,
    documentType: String,
    createdAt: Long,
    duplicate: Boolean = false,
): PrintJobEntity = PrintJobEntity(id, documentId, "PENDING", duplicate, createdAt, documentType)
