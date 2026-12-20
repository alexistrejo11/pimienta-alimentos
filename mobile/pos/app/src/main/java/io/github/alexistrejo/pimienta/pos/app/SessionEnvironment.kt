package io.github.alexistrejo.pimienta.pos.app

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.update.ReleaseCheckOutcome
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PosPolicy
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.SyncStatus
import kotlinx.coroutines.flow.Flow

// Reads and observes the active database the session screens are routed from, as domain DTOs.
interface SessionDataSource {
    fun syncState(): SyncStatus?
    fun users(): List<LocalUser>
    fun products(): List<Product>
    fun activeShift(): Shift?
    fun observeProducts(): Flow<List<Product>>
    fun observeUsers(): Flow<List<LocalUser>>
    fun observePolicy(): Flow<PosPolicy?>
    fun observeSyncState(): Flow<SyncStatus?>
    fun observePendingEvents(): Flow<Int>
    fun observeActiveShift(): Flow<Shift?>
}

/**
 * Existing application services the [SessionCoordinator] orchestrates.
 * Each method delegates to the service that already owns the behavior; the port exists so
 * the coordinator's state machine can be unit-tested without Room, Keystore, or WorkManager.
 * Blocking methods are called by the coordinator on its IO dispatcher.
 */
interface SessionEnvironment {
    val isDebug: Boolean
    fun currentMode(): RuntimeMode
    fun dataSource(mode: RuntimeMode): SessionDataSource
    suspend fun awaitActiveDatabaseReady()

    fun hasAccessToken(): Boolean
    fun hasRefreshToken(): Boolean
    fun isProductionEnrolled(): Boolean

    suspend fun enroll(code: String, name: String)
    fun needsEnrollment(): Boolean
    fun resetForReenrollment(reason: String)

    fun enqueueSync()
    suspend fun runForegroundSync(): String

    fun enterTrainingMode()
    fun exitTrainingMode()
    fun resetTrainingPlayground()
    fun modeSwitchAuthorizers(): List<LocalUser>
    fun authenticateModeSwitch(userId: String, pin: String): Boolean

    fun cachedUpdateVersionName(): String?
    suspend fun checkForUpdate(): ReleaseCheckOutcome
}
