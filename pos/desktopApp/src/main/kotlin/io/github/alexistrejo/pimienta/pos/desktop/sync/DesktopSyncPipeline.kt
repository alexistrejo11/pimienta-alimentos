package io.github.alexistrejo.pimienta.pos.desktop.sync

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApi
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceApiFactory
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSessionPolicy
import io.github.alexistrejo.pimienta.pos.data.sync.EventResult
import io.github.alexistrejo.pimienta.pos.data.sync.EventsRequest
import io.github.alexistrejo.pimienta.pos.data.sync.EventsResponse
import io.github.alexistrejo.pimienta.pos.data.sync.PosSyncErrorPolicy
import io.github.alexistrejo.pimienta.pos.data.sync.TelemetryBatchRequest
import io.github.alexistrejo.pimienta.pos.data.sync.TelemetryHealthDto
import io.github.alexistrejo.pimienta.pos.data.sync.TelemetryLogDto
import io.github.alexistrejo.pimienta.pos.data.sync.TokenRotationOutcome
import io.github.alexistrejo.pimienta.pos.data.sync.traceIdOf
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.time.Instant
import java.util.concurrent.TimeUnit

// Outcome of one Desktop sync attempt; same values and meaning as Mobile PosSyncNowOutcome.
enum class DesktopSyncOutcome {
    SUCCESS,
    RETRY,
    FAILURE,
    SKIPPED,
}

/**
 * Pushes the outbox and pulls catalog/operators, ported from Mobile PosSyncPipeline with the same
 * order, statuses, messages and backoff. Platform differences only:
 *  - DAOs are suspend, so a cancelled run rethrows CancellationException instead of marking events;
 *    rows left IN_FLIGHT are recovered by the next run exactly as after a killed Mobile worker.
 *  - Reading the access token can fail on Desktop (locked keyring); that is a retry, never a reset.
 *  - Reenrollment cleanup (Mobile ProvisioningRepository.resetForReenrollment) lives here, and
 *    [onReenrollmentRequired] replaces TaskScheduler.cancelSync().
 */
class DesktopSyncPipeline(
    private val provider: DesktopDatabaseProvider,
    private val session: DeviceSession,
    private val catalogSync: DesktopCatalogSync,
    private val appVersionName: String,
    private val onReenrollmentRequired: () -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val db get() = provider.database(RuntimeMode.PRODUCTION)
    private val json = DeviceApiFactory.json()
    private val telemetryLogger get() = DesktopTelemetryLogger(db, now)

    // Access token this run started with, to detect that another run already refreshed it.
    private var currentRunAccess: String? = null

    private companion object {
        // Two overlapping runs would requeue each other's in-flight events and race on their status.
        val runMutex = Mutex()
    }

    suspend fun run(): DesktopSyncOutcome = runMutex.withLock { runLocked(refreshedOnce = false) }

    private suspend fun runLocked(refreshedOnce: Boolean): DesktopSyncOutcome {
        if (provider.modes.mode() != RuntimeMode.PRODUCTION) return DesktopSyncOutcome.SKIPPED
        val state = db.syncAndPrintDao().currentSyncState() ?: return DesktopSyncOutcome.SKIPPED
        val baseUrl = state.baseUrl?.trim()?.let { if (it.endsWith("/")) it else "$it/" }
            ?: return DesktopSyncOutcome.SKIPPED
        val device = db.userAndDeviceDao().currentDevice() ?: return DesktopSyncOutcome.SKIPPED
        currentRunAccess = try {
            session.access()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            saveState(state) { it.copy(status = "RETRYING", lastError = e.message ?: e.javaClass.simpleName) }
            return DesktopSyncOutcome.RETRY
        }
        if (currentRunAccess == null) {
            return refreshAccess(state, baseUrl, refreshedOnce)
        }
        val api = session.authenticatedApi(baseUrl)
        var acceptedResults = emptyList<EventResult>()
        var eventsError: Exception? = null

        // Pushes pending outbox events; handles rejections or temporary push failures gracefully.
        try {
            val dao = db.syncAndPrintDao()
            dao.recoverInFlight(now())
            dao.resetBackoffForSync()
            val events = dao.eligibleOutboxEvents(now(), 50)
            if (events.isNotEmpty()) {
                val inFlightIds = events.map { it.id }
                dao.markInFlight(inFlightIds)
                val siteId = device.siteId ?: run {
                    uploadTelemetry(api, device.id, null, state)
                    return DesktopSyncOutcome.SUCCESS
                }
                try {
                    val response = api.events(EventsRequest(events.map { it.toEnvelope(device.id, siteId, json) }))
                    acceptedResults = applyResults(events, response)
                } catch (e: HttpException) {
                    if ((e.code() == 400 || e.code() == 422) && events.size > 1) {
                        // One bad event must not reject the whole batch; isolate it by resending one at a time.
                        val isolated = pushOneByOne(api, events, device.id, siteId)
                        acceptedResults = isolated.first
                        eventsError = isolated.second
                    } else if (e.code() == 400 || e.code() == 422) {
                        rejectAlone(events.single(), e)
                    } else {
                        inFlightIds.forEach { dao.markFailedRetryable(it, now() + backoff(1), e.message()) }
                        eventsError = e
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    inFlightIds.forEach { dao.markFailedRetryable(it, now() + backoff(1), e.message ?: "events push failed") }
                    eventsError = e
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            eventsError = e
        }

        // Pulls catalog changes or bootstrap snapshot so catalog freshness is not blocked by outbox errors.
        // A pending device rename is pushed first so a bootstrap snapshot cannot restore the old server name.
        var deviceNameSynced = true
        return try {
            deviceNameSynced = catalogSync.pushPendingDeviceName(api)
            val current = db.syncAndPrintDao().currentSyncState() ?: state
            val localIncomplete = db.catalogDao().countProducts() == 0 || db.userAndDeviceDao().countUsers() == 0
            if (current.changesCursor == null || localIncomplete) {
                catalogSync.applyBootstrap(api.bootstrap(), acceptedResults)
                if (!deviceNameSynced) catalogSync.reapplyPendingDeviceName()
            } else {
                catalogSync.applyChanges(api.changes(current.changesCursor!!), acceptedResults)
            }
            uploadTelemetry(api, device.id, device.siteId, state)
            saveState(state) {
                it.copy(
                    lastSuccessfulAtEpochMillis = now(),
                    lastError = eventsError?.message,
                    status = if (eventsError == null) "ONLINE" else "RETRYING",
                )
            }
            if (eventsError != null) DesktopSyncOutcome.RETRY else DesktopSyncOutcome.SUCCESS
        } catch (e: HttpException) {
            recordDiagnostic("ERROR", "sync_http_failure", "POS sync HTTP ${e.code()}", traceIdOf(e))
            if (e.code() != 401 && e.code() != 403) {
                val retrying = (db.syncAndPrintDao().currentSyncState() ?: state).copy(status = "RETRYING")
                uploadTelemetry(api, device.id, device.siteId, retrying)
            }
            when {
                e.code() == 401 -> refreshAccess(state, baseUrl, refreshedOnce)
                e.code() == 403 -> {
                    resetForReenrollment(DeviceSessionPolicy.revokedDeviceMessage())
                    DesktopSyncOutcome.FAILURE
                }
                PosSyncErrorPolicy.requiresBootstrap(e) -> {
                    try {
                        catalogSync.applyBootstrap(session.authenticatedApi(baseUrl).bootstrap(), acceptedResults)
                        if (!deviceNameSynced) catalogSync.reapplyPendingDeviceName()
                        saveState(state) { it.copy(lastSuccessfulAtEpochMillis = now(), lastError = null, status = "ONLINE") }
                        DesktopSyncOutcome.SUCCESS
                    } catch (bootstrapError: Exception) {
                        if (bootstrapError is CancellationException) throw bootstrapError
                        saveState(state) {
                            it.copy(status = "RETRYING", lastError = bootstrapError.message ?: "bootstrap after cursor 409 failed")
                        }
                        DesktopSyncOutcome.RETRY
                    }
                }
                else -> {
                    saveState(state) { it.copy(status = "RETRYING", lastError = e.message()) }
                    DesktopSyncOutcome.RETRY
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            recordDiagnostic("ERROR", "sync_failure", "POS sync ${e.javaClass.simpleName}", traceIdOf(e))
            val retrying = (db.syncAndPrintDao().currentSyncState() ?: state).copy(status = "RETRYING")
            uploadTelemetry(api, device.id, device.siteId, retrying)
            saveState(state) { it.copy(status = "RETRYING", lastError = e.message ?: e.javaClass.simpleName) }
            DesktopSyncOutcome.RETRY
        }
    }

    /**
     * Clears the local session so this Desktop can enroll again after revoke or a dead refresh token.
     * Keeps the stable device publicId and the operational outbox, like Mobile.
     */
    suspend fun resetForReenrollment(reason: String) {
        session.clearTokens()
        provider.transactionRunner(RuntimeMode.PRODUCTION).write {
            catalogDao().clearProducts()
            userAndDeviceDao().clearUsers()
            catalogDao().clearSites()
            val current = syncAndPrintDao().currentSyncState() ?: SyncStateEntity()
            syncAndPrintDao().upsertSyncState(
                current.copy(
                    baseUrl = null,
                    changesCursor = null,
                    bootstrapSnapshotId = null,
                    lastSuccessfulAtEpochMillis = null,
                    lastError = reason,
                    status = "REQUIRES_REENROLLMENT",
                ),
            )
        }
        onReenrollmentRequired()
    }

    // Rotates access then continues this same run so a manual sync can await a real pull.
    // Mutex/NonCancellable/already-rotated detection live inside DeviceSession.rotateAccessToken.
    private suspend fun refreshAccess(state: SyncStateEntity, baseUrl: String, refreshedOnce: Boolean): DesktopSyncOutcome {
        return when (val outcome = session.rotateAccessToken(baseUrl, currentRunAccess)) {
            TokenRotationOutcome.Rotated,
            TokenRotationOutcome.AlreadyFresh ->
                if (refreshedOnce) DesktopSyncOutcome.RETRY else runLocked(refreshedOnce = true)
            TokenRotationOutcome.MissingRefresh -> {
                resetForReenrollment(DeviceSessionPolicy.missingRefreshTokenMessage())
                DesktopSyncOutcome.FAILURE
            }
            is TokenRotationOutcome.ReenrollmentRequired -> {
                resetForReenrollment(DeviceSessionPolicy.invalidRefreshTokenMessage())
                DesktopSyncOutcome.FAILURE
            }
            is TokenRotationOutcome.Transient -> {
                saveState(state) { it.copy(status = "RETRYING", lastError = DeviceSessionPolicy.syncRetryMessage(outcome.error)) }
                DesktopSyncOutcome.RETRY
            }
        }
    }

    // Marks each event by its server result and returns the ones the server kept.
    private suspend fun applyResults(events: List<OutboxEventEntity>, response: EventsResponse): List<EventResult> {
        val dao = db.syncAndPrintDao()
        val received = response.results.map { it.eventId }.toSet()
        response.results.forEach { result ->
            when (result.status.uppercase()) {
                "ACCEPTED", "DUPLICATE", "REQUIRES_REVIEW" -> Unit
                "REJECTED" -> dao.markRejected(result.eventId, result.message ?: "event rejected")
                else -> dao.markFailedRetryable(result.eventId, now() + backoff(1), result.message ?: "unknown result")
            }
        }
        events.filter { it.id !in received }.forEach {
            dao.markFailedRetryable(it.id, now() + backoff(1), "server did not return a result")
        }
        return response.results.filter { it.status.uppercase() in setOf("ACCEPTED", "DUPLICATE", "REQUIRES_REVIEW") }
    }

    // Sends events in sequence order; on a non-validation failure the rest stay queued for the next run.
    private suspend fun pushOneByOne(
        api: DeviceApi,
        events: List<OutboxEventEntity>,
        deviceId: String,
        siteId: String,
    ): Pair<List<EventResult>, Exception?> {
        val accepted = mutableListOf<EventResult>()
        val ordered = events.sortedBy { it.sequence }
        ordered.forEachIndexed { index, event ->
            try {
                val response = api.events(EventsRequest(listOf(event.toEnvelope(deviceId, siteId, json))))
                accepted += applyResults(listOf(event), response)
            } catch (e: HttpException) {
                if (e.code() == 400 || e.code() == 422) {
                    rejectAlone(event, e)
                } else {
                    retryRemaining(ordered.drop(index), e.message())
                    return accepted to e
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                retryRemaining(ordered.drop(index), e.message ?: "events push failed")
                return accepted to e
            }
        }
        return accepted to null
    }

    private suspend fun rejectAlone(event: OutboxEventEntity, e: HttpException) {
        db.syncAndPrintDao().markRejected(event.id, "HTTP ${e.code()}: ${e.message()}")
        recordDiagnostic("ERROR", "sync_event_rejected", "POS event ${event.type} seq=${event.sequence} id=${event.id} rejected with HTTP ${e.code()}", traceIdOf(e))
    }

    private suspend fun retryRemaining(events: List<OutboxEventEntity>, message: String) {
        events.forEach { db.syncAndPrintDao().markFailedRetryable(it.id, now() + backoff(1), message) }
    }

    private suspend fun recordDiagnostic(level: String, type: String, message: String, traceId: String? = null) {
        try {
            telemetryLogger.record(level, type, message, traceId = traceId)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
        }
    }

    private suspend fun uploadTelemetry(api: DeviceApi, deviceId: String, siteId: String?, state: SyncStateEntity) {
        try {
            val dao = db.syncAndPrintDao()
            val rows = dao.pendingTelemetry(50)
            val at = now()
            val oldest = dao.oldestPendingEventAt()?.let { ((at - it).coerceAtLeast(0) / 1000) } ?: 0
            val batch = TelemetryBatchRequest(
                events = rows.map {
                    TelemetryLogDto(it.schemaVersion, it.eventType, it.level, it.message, it.stack, Instant.ofEpochMilli(it.occurredAtEpochMillis).toString(), it.traceId)
                },
                health = TelemetryHealthDto(state.status, dao.pendingEventCount(), oldest, appVersionName),
            )
            api.telemetry(batch)
            if (rows.isNotEmpty()) dao.deleteTelemetry(rows.map { it.id })
        } catch (e: Exception) {
            // Keep the local queue for a later attempt.
            if (e is CancellationException) throw e
        }
    }

    // Re-reads the latest row so writes made during this run (cursor, snapshot id) are preserved.
    private suspend fun saveState(fallback: SyncStateEntity, change: (SyncStateEntity) -> SyncStateEntity) {
        val dao = db.syncAndPrintDao()
        dao.upsertSyncState(change(dao.currentSyncState() ?: fallback))
    }

    private fun backoff(attempt: Int) = minOf(TimeUnit.HOURS.toMillis(6), TimeUnit.MINUTES.toMillis(1L shl minOf(attempt, 8)))
}
