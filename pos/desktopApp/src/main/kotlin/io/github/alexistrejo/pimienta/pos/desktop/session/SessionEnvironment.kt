package io.github.alexistrejo.pimienta.pos.desktop.session

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PosPolicy
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.desktop.update.ReleaseCheckOutcome
import io.github.alexistrejo.pimienta.pos.domain.SyncStatus
import kotlinx.coroutines.flow.Flow

// Reads and observes the active database the session screens are routed from, as domain DTOs.
interface SessionDataSource {
    suspend fun syncState(): SyncStatus?
    suspend fun users(): List<LocalUser>
    suspend fun products(): List<Product>
    suspend fun activeShift(): Shift?
    fun observeProducts(): Flow<List<Product>>
    fun observeUsers(): Flow<List<LocalUser>>
    fun observePolicy(): Flow<PosPolicy?>
    fun observeSyncState(): Flow<SyncStatus?>
    fun observePendingEvents(): Flow<Int>
    fun observeActiveShift(): Flow<Shift?>
}

/**
 * Existing application services the [SessionCoordinator] orchestrates, same port as Mobile.
 * Methods that block on Mobile (Room, Keystore) are suspend here because Desktop's DAOs and
 * container are suspend; the coordinator still calls them on its IO dispatcher.
 */
interface SessionEnvironment {
    val isDebug: Boolean
    fun currentMode(): RuntimeMode
    fun dataSource(mode: RuntimeMode): SessionDataSource
    suspend fun awaitActiveDatabaseReady()

    fun hasAccessToken(): Boolean
    fun hasRefreshToken(): Boolean
    suspend fun isProductionEnrolled(): Boolean

    suspend fun enroll(code: String, name: String)
    suspend fun needsEnrollment(): Boolean
    suspend fun resetForReenrollment(reason: String)

    fun enqueueSync()
    suspend fun runForegroundSync(): String

    suspend fun enterTrainingMode()
    suspend fun exitTrainingMode()
    suspend fun resetTrainingPlayground()
    suspend fun modeSwitchAuthorizers(): List<LocalUser>
    suspend fun authenticateModeSwitch(userId: String, pin: String): Boolean

    fun cachedUpdateVersionName(): String?
    suspend fun checkForUpdate(): ReleaseCheckOutcome
}
