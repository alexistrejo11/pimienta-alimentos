package io.github.alexistrejo.pimienta.pos.desktop.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Keeps a durable idempotent event until the sync pipeline delivers it to the backend.
@Entity(tableName = "outbox_event", indices = [Index(value = ["sequence"], unique = true), Index(value = ["status"])])
data class OutboxEventEntity(
    @PrimaryKey val id: String,
    val sequence: Long,
    val type: String,
    val aggregateId: String,
    val status: String,
    val createdAtEpochMillis: Long,
    val schemaVersion: Int = 1,
    val deviceId: String? = null,
    val siteId: String? = null,
    val shiftId: String? = null,
    val occurredAtEpochMillis: Long = createdAtEpochMillis,
    val payloadJson: String? = null,
    val attemptCount: Int = 0,
    val nextAttemptAtEpochMillis: Long = 0,
    val lastError: String? = null,
    val resultStatus: String? = null,
    val incidentId: String? = null,
) {
    // Reuses the immutable event id as the backend idempotency key.
    val idempotencyKey: String get() = id
}

// Tracks the local sync cursor and latest sync health for the active database.
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = 1,
    val baseUrl: String? = null,
    val changesCursor: String? = null,
    val bootstrapSnapshotId: String? = null,
    val lastSuccessfulAtEpochMillis: Long? = null,
    val lastError: String? = null,
    val status: String = "NOT_CONFIGURED",
)

// Keeps bounded diagnostic events until the next successful telemetry upload.
@Entity(tableName = "telemetry_event")
data class TelemetryEventEntity(
    @PrimaryKey val id: String,
    val schemaVersion: Int = 1,
    val eventType: String,
    val level: String,
    val message: String,
    val stack: String? = null,
    val occurredAtEpochMillis: Long,
    val createdAtEpochMillis: Long = occurredAtEpochMillis,
    val traceId: String? = null,
)

// Keeps a durable print request and its latest delivery diagnostic.
@Entity(tableName = "print_job", indices = [Index(value = ["status"]), Index(value = ["saleId"])])
data class PrintJobEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val status: String,
    val duplicate: Boolean,
    val createdAtEpochMillis: Long,
    val documentType: String = "SALE",
    val templateVersion: Int = 1,
    val attemptCount: Int = 0,
    val lastAttemptAtEpochMillis: Long? = null,
    val lastError: String? = null,
)
