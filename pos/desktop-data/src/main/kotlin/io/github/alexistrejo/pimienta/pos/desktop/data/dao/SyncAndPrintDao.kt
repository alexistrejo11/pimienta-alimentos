package io.github.alexistrejo.pimienta.pos.desktop.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.TelemetryEventEntity
import kotlinx.coroutines.flow.Flow

// Manages durable outbox events, sync state, telemetry queue, and print jobs.
@Dao
interface SyncAndPrintDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutboxEvent(event: OutboxEventEntity)

    @Query("SELECT * FROM outbox_event ORDER BY sequence ASC")
    suspend fun listOutboxEvents(): List<OutboxEventEntity>

    @Query("SELECT * FROM outbox_event WHERE status = :status ORDER BY sequence ASC")
    suspend fun listOutboxEventsByStatus(status: String): List<OutboxEventEntity>

    @Query("SELECT COUNT(*) FROM outbox_event")
    suspend fun countOutboxEvents(): Int

    @Query("SELECT COUNT(*) FROM outbox_event WHERE status = 'PENDING'")
    fun observePendingOutboxCount(): Flow<Int>

    // Outbox queue transitions: same SQL as Mobile SyncDao.
    @Query("SELECT * FROM outbox_event WHERE status IN ('PENDING','FAILED_RETRYABLE','RETRY') AND nextAttemptAtEpochMillis <= :now ORDER BY sequence LIMIT :limit")
    suspend fun eligibleOutboxEvents(now: Long, limit: Int): List<OutboxEventEntity>

    @Query("UPDATE outbox_event SET status = 'IN_FLIGHT' WHERE id IN (:ids)")
    suspend fun markInFlight(ids: List<String>)

    @Query("UPDATE outbox_event SET status = 'SYNCED', resultStatus = :result, incidentId = :incident, lastError = :message WHERE id = :id")
    suspend fun markSynced(id: String, result: String?, incident: String?, message: String?)

    @Query("UPDATE outbox_event SET status = 'REJECTED', resultStatus = 'REJECTED', lastError = :message WHERE id = :id")
    suspend fun markRejected(id: String, message: String?)

    @Query("UPDATE outbox_event SET status = 'FAILED_RETRYABLE', attemptCount = attemptCount + 1, nextAttemptAtEpochMillis = :next, lastError = :message WHERE id = :id AND status != 'REJECTED'")
    suspend fun markFailedRetryable(id: String, next: Long, message: String)

    // Returns events left IN_FLIGHT by an interrupted run to the retry queue.
    @Query("UPDATE outbox_event SET status = 'FAILED_RETRYABLE', nextAttemptAtEpochMillis = :next WHERE status = 'IN_FLIGHT'")
    suspend fun recoverInFlight(next: Long)

    // Clears retry backoff timers so a sync attempt retries pending outbox events immediately.
    @Query("UPDATE outbox_event SET nextAttemptAtEpochMillis = 0 WHERE status IN ('PENDING', 'FAILED_RETRYABLE', 'RETRY')")
    suspend fun resetBackoffForSync()

    // Health figures sent with telemetry: same SQL as Mobile OperationsDao.
    @Query("SELECT COUNT(*) FROM outbox_event WHERE status IN ('PENDING', 'IN_FLIGHT', 'FAILED_RETRYABLE', 'RETRY')")
    suspend fun pendingEventCount(): Int

    @Query("SELECT MIN(createdAtEpochMillis) FROM outbox_event WHERE status IN ('PENDING','RETRY')")
    suspend fun oldestPendingEventAt(): Long?

    // Pending badge in the UI: same SQL as Mobile OperationsDao.observePendingEventCount.
    @Query("SELECT COUNT(*) FROM outbox_event WHERE status IN ('PENDING', 'IN_FLIGHT', 'FAILED_RETRYABLE', 'RETRY')")
    fun observePendingEventCount(): Flow<Int>

    @Query("SELECT * FROM sync_state WHERE id = 1")
    fun observeSyncState(): Flow<SyncStateEntity?>

    // Read-only status lookups for history and devices screens — same SQL as Mobile OperationsDao.
    @Query("SELECT status FROM outbox_event WHERE aggregateId = :aggregateId AND type = :type ORDER BY sequence DESC LIMIT 1")
    suspend fun outboxEventStatus(aggregateId: String, type: String): String?

    @Query("SELECT status FROM print_job WHERE saleId = :documentId AND documentType = :documentType ORDER BY createdAtEpochMillis DESC LIMIT 1")
    suspend fun latestPrintJobStatus(documentId: String, documentType: String): String?

    @Query("SELECT * FROM print_job WHERE status IN ('PENDING', 'FAILED') ORDER BY createdAtEpochMillis DESC")
    suspend fun pendingPrintJobs(): List<PrintJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    suspend fun currentSyncState(): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelemetryEvent(event: TelemetryEventEntity)

    @Query("SELECT * FROM telemetry_event ORDER BY occurredAtEpochMillis ASC")
    suspend fun listTelemetryEvents(): List<TelemetryEventEntity>

    // Telemetry queue: same SQL as Mobile OperationsDao.
    @Query("SELECT * FROM telemetry_event ORDER BY createdAtEpochMillis LIMIT :limit")
    suspend fun pendingTelemetry(limit: Int): List<TelemetryEventEntity>

    @Query("DELETE FROM telemetry_event WHERE id IN (:ids)")
    suspend fun deleteTelemetry(ids: List<String>)

    @Query("DELETE FROM telemetry_event WHERE id IN (SELECT id FROM telemetry_event ORDER BY createdAtEpochMillis LIMIT -1 OFFSET :maxEntries)")
    suspend fun trimTelemetry(maxEntries: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPrintJob(job: PrintJobEntity)

    @Query("SELECT * FROM print_job WHERE status = :status ORDER BY createdAtEpochMillis ASC")
    suspend fun listPrintJobsByStatus(status: String): List<PrintJobEntity>

    // Print queue transitions: same SQL as Mobile OperationsDao.
    @Query("SELECT * FROM print_job WHERE status = 'PENDING' OR (status = 'FAILED' AND IFNULL(lastError, '') != 'UNSUPPORTED') ORDER BY createdAtEpochMillis ASC LIMIT 1")
    suspend fun nextPrintJob(): PrintJobEntity?

    // Claims a job; returns 0 when another drain already took it.
    @Query("UPDATE print_job SET status = 'PRINTING', attemptCount = attemptCount + 1, lastAttemptAtEpochMillis = :attemptedAt, lastError = NULL WHERE id = :id AND status IN ('PENDING', 'FAILED')")
    suspend fun markPrintJobPrinting(id: String, attemptedAt: Long): Int

    // Returns PRINTING rows left behind by a killed process to the retry queue.
    @Query("UPDATE print_job SET status = 'FAILED', lastError = :error WHERE status = 'PRINTING' AND (lastAttemptAtEpochMillis IS NULL OR lastAttemptAtEpochMillis < :olderThan)")
    suspend fun reclaimStalePrintingJobs(olderThan: Long, error: String): Int

    @Query("UPDATE print_job SET status = :status, lastError = :error WHERE id = :id")
    suspend fun finishPrintJob(id: String, status: String, error: String?)

    @Query("SELECT * FROM print_job WHERE id = :id LIMIT 1")
    suspend fun findPrintJob(id: String): PrintJobEntity?

    @Query("SELECT COUNT(*) FROM print_job")
    suspend fun countPrintJobs(): Int
}
