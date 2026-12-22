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

    // Same SQL as Mobile SyncDao.markSynced: records the server result once the event is acknowledged.
    @Query("UPDATE outbox_event SET status = 'SYNCED', resultStatus = :result, incidentId = :incident, lastError = :message WHERE id = :id")
    suspend fun markSynced(id: String, result: String?, incident: String?, message: String?)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    suspend fun currentSyncState(): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelemetryEvent(event: TelemetryEventEntity)

    @Query("SELECT * FROM telemetry_event ORDER BY occurredAtEpochMillis ASC")
    suspend fun listTelemetryEvents(): List<TelemetryEventEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPrintJob(job: PrintJobEntity)

    @Query("SELECT * FROM print_job WHERE status = :status ORDER BY createdAtEpochMillis ASC")
    suspend fun listPrintJobsByStatus(status: String): List<PrintJobEntity>

    @Query("SELECT COUNT(*) FROM print_job")
    suspend fun countPrintJobs(): Int
}
