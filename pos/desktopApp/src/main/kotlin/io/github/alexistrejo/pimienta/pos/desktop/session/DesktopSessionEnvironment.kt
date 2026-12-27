package io.github.alexistrejo.pimienta.pos.desktop.session

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopAppContainer
import io.github.alexistrejo.pimienta.pos.desktop.app.repository
import io.github.alexistrejo.pimienta.pos.desktop.sync.runForegroundSync
import io.github.alexistrejo.pimienta.pos.desktop.update.PosDesktopUpdater
import io.github.alexistrejo.pimienta.pos.desktop.update.ReleaseCheckOutcome
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopPosQueries
import io.github.alexistrejo.pimienta.pos.domain.LocalUser

// Same production API as Mobile; Desktop enrolls against it outside debug builds too.
const val PRODUCTION_API_URL = "https://api.pimienta-alimentos.com"

// Desktop wiring of the session ports onto the container services (Mobile AndroidSessionEnvironment).
internal class DesktopSessionEnvironment(private val container: DesktopAppContainer) : SessionEnvironment {
    private val provider get() = container.provider
    private val session get() = container.session
    private val updater by lazy { PosDesktopUpdater(dataDir = container.dataDir) }

    override val isDebug: Boolean = container.isDebug
    override fun currentMode(): RuntimeMode = container.mode
    override fun dataSource(mode: RuntimeMode): SessionDataSource = QueriesSessionDataSource(container.repository(mode).queries)
    override suspend fun awaitActiveDatabaseReady() = container.awaitActiveDatabaseReady()

    // A locked or broken OS keyring counts as "token present": the sync then records RETRYING with the
    // keyring error instead of the UI wiping the enrollment (Desktop handoff rule).
    override fun hasAccessToken(): Boolean = runCatching { session.access() != null }.getOrDefault(true)
    override fun hasRefreshToken(): Boolean = runCatching { session.refresh() != null }.getOrDefault(true)
    override suspend fun isProductionEnrolled(): Boolean = productionSyncState()?.baseUrl != null

    override suspend fun enroll(code: String, name: String) {
        container.enroller.enroll(PRODUCTION_API_URL, code, name)
    }

    override suspend fun needsEnrollment(): Boolean {
        val state = productionSyncState()
        return state?.baseUrl.isNullOrBlank() || state?.status == "REQUIRES_REENROLLMENT"
    }

    override suspend fun resetForReenrollment(reason: String) = container.syncPipeline.resetForReenrollment(reason)

    override fun enqueueSync() = container.taskScheduler.enqueueSync()
    override suspend fun runForegroundSync(): String = runForegroundSync(container.syncPipeline, provider)

    override suspend fun enterTrainingMode() = container.enterTrainingMode()
    override suspend fun exitTrainingMode() = container.exitTrainingMode()
    override suspend fun resetTrainingPlayground() = container.resetTrainingPlayground()

    // Managers/admins from production plus the active database, so a training-only admin can also leave training.
    override suspend fun modeSwitchAuthorizers(): List<LocalUser> {
        val prodUsers = container.repository(RuntimeMode.PRODUCTION).queries.users()
        val activeUsers = container.repository().queries.users()
        return (prodUsers + activeUsers)
            .filter { it.active && it.isManagerOrAdmin }
            .distinctBy { it.id }
    }

    override suspend fun authenticateModeSwitch(userId: String, pin: String): Boolean =
        container.repository(RuntimeMode.PRODUCTION).authenticate(userId, pin) ||
            container.repository().authenticate(userId, pin)

    override fun cachedUpdateVersionName(): String? = updater.cachedUpdateVersionName()
    override suspend fun checkForUpdate(): ReleaseCheckOutcome = updater.check(force = false)

    private suspend fun productionSyncState() =
        provider.transactionRunner(RuntimeMode.PRODUCTION).database.syncAndPrintDao().currentSyncState()
}

// Adapts the active-mode queries to the coordinator's data port.
private class QueriesSessionDataSource(private val queries: DesktopPosQueries) : SessionDataSource {
    override suspend fun syncState() = queries.syncState()
    override suspend fun users() = queries.users()
    override suspend fun products() = queries.products()
    override suspend fun activeShift() = queries.activeShift()
    override fun observeProducts() = queries.observeProducts()
    override fun observeUsers() = queries.observeUsers()
    override fun observePolicy() = queries.observePolicy()
    override fun observeSyncState() = queries.observeSyncState()
    override fun observePendingEvents() = queries.observePendingEvents()
    override fun observeActiveShift() = queries.observeActiveShift()
}
