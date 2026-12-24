package io.github.alexistrejo.pimienta.pos.desktop.app

import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDataPaths
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrintScheduler
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterPreferences
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopTaskScheduler
import io.github.alexistrejo.pimienta.pos.desktop.printing.drainPrintQueue
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopCatalogSync
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopDeviceConfigStore
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopDeviceTokenStore
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopEnrollDevice
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopRemoteCalls
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopSecretBackend
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopSecretBackends
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopSyncPipeline
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopSyncScheduler
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopApproveShiftClose
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopAuthenticateUser
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopCancelCashSale
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopConfirmSale
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopOpenShift
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopRecordCashWithdrawal
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopRecordInventoryMovement
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopRejectCashCount
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopRequestTicketReprint
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopSubmitCashCount
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Files
import java.nio.file.Path

/**
 * Process-wide composition root, the Desktop counterpart of Mobile PosApplication:
 * owns the two isolated databases, the device session, local settings, printer choice and the
 * sync and print schedulers, and starts only the services of the active mode.
 * The UI and every background run must share this single instance, like Mobile's posDatabaseProvider().
 */
class DesktopAppContainer(
    val dataDir: Path = DesktopDataPaths.defaultDataDir(),
    val isDebug: Boolean = false,
    val appVersionName: String,
    secrets: DesktopSecretBackend = DesktopSecretBackends.forCurrentOs(dataDir),
    private val trainingTemplate: DesktopTrainingTemplate = DesktopTrainingTemplate(),
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AutoCloseable {
    val provider = DesktopDatabaseProvider(DesktopRuntimeModeStore(dataDir.resolve(MODE_FILE_NAME), isDebug), dataDir)

    // One device API session per process, shared by the UI, enrollment and the sync pipeline.
    val session = DeviceSession(DesktopDeviceTokenStore(secrets))
    val deviceConfig = DesktopDeviceConfigStore(dataDir.resolve(DEVICE_CONFIG_FILE_NAME))
    val localSettings: LocalSettings = DesktopLocalSettings(dataDir.resolve(LOCAL_SETTINGS_FILE_NAME))
    val printerPreferences = DesktopPrinterPreferences(dataDir.resolve(DesktopPrinterPreferences.FILE_NAME))

    val catalogSync = DesktopCatalogSync(provider, deviceConfig)
    val syncPipeline: DesktopSyncPipeline = DesktopSyncPipeline(
        provider,
        session,
        catalogSync,
        appVersionName,
        // A revoked device must stop background sync until it is enrolled again.
        onReenrollmentRequired = { syncScheduler.cancelSync() },
    )
    val syncScheduler = DesktopSyncScheduler(scope, syncPipeline::run)
    val printScheduler = DesktopPrintScheduler(scope, { drainPrintQueue(provider, printerPreferences) })
    val taskScheduler = DesktopTaskScheduler(syncScheduler, printScheduler)
    val enroller = DesktopEnrollDevice(provider, session, deviceConfig, catalogSync, appVersionName, isDebug)
    internal val remoteCalls = DesktopRemoteCalls(provider, session, catalogSync, deviceConfig)

    // Signals when a cold-start training import has finished (or is not needed).
    private val trainingReady = CompletableDeferred<Unit>()

    val mode: RuntimeMode get() = provider.modes.mode()

    // Mobile PosApplication.onCreate: training seeds itself off the caller; production starts sync and print.
    fun start() {
        when (mode) {
            RuntimeMode.SANDBOX -> {
                taskScheduler.cancelSync()
                taskScheduler.cancelPrint()
                scope.launch {
                    try {
                        ensureTrainingScratchInitialized()
                        taskScheduler.enqueuePrint()
                    } finally {
                        trainingReady.complete(Unit)
                    }
                }
            }
            RuntimeMode.PRODUCTION -> {
                trainingReady.complete(Unit)
                taskScheduler.enqueueSync()
                taskScheduler.enqueuePrint()
            }
        }
    }

    // Suspends until the training import is safe to read (no-op in production).
    suspend fun awaitActiveDatabaseReady() {
        if (mode == RuntimeMode.SANDBOX) trainingReady.await()
    }

    suspend fun enterTrainingMode() {
        provider.modes.setMode(RuntimeMode.SANDBOX)
        taskScheduler.cancelSync()
        taskScheduler.cancelPrint()
        resetTrainingScratch()
        taskScheduler.enqueuePrint()
        trainingReady.complete(Unit)
    }

    suspend fun exitTrainingMode() {
        provider.modes.setMode(RuntimeMode.PRODUCTION)
        taskScheduler.cancelPrint()
        provider.resetTrainingDatabase()
        taskScheduler.enqueueSync()
        taskScheduler.enqueuePrint()
    }

    suspend fun resetTrainingPlayground() {
        if (mode != RuntimeMode.SANDBOX) return
        taskScheduler.cancelPrint()
        resetTrainingScratch()
        taskScheduler.enqueuePrint()
    }

    // Use cases bound to one mode's database, so a runner and its PIN check never read different databases.
    fun operations(mode: RuntimeMode = this.mode) = DesktopOperations(provider, localSettings, mode)

    /**
     * Orderly exit when the cashier closes the window: stops sync and print, waits for their current
     * pass (a ticket being sent to the printer, a sync batch), lets in-flight sales and closes commit,
     * then closes the databases. Everything shares one [timeoutMillis] budget; returns false if it ran out.
     */
    suspend fun shutdown(timeoutMillis: Long = SHUTDOWN_TIMEOUT_MILLIS): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        taskScheduler.cancelSync()
        taskScheduler.cancelPrint()
        val background = scope.coroutineContext.job
        background.cancelChildren()
        val backgroundDone = withTimeoutOrNull(timeoutMillis) { background.children.toList().joinAll() } != null
        val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(0L)
        val writesDone = provider.closeGracefully(remaining)
        scope.cancel()
        return backgroundDone && writesDone
    }

    // Immediate close for tests and error paths; the window uses [shutdown].
    override fun close() {
        scope.cancel()
        provider.close()
    }

    private suspend fun ensureTrainingScratchInitialized() {
        // Checked before the provider opens (and so creates) the training file.
        if (!Files.exists(DesktopDataPaths.databasePath(RuntimeMode.SANDBOX, dataDir))) {
            resetTrainingScratch()
        } else {
            // Keep playground sales, but pick up new template users such as the demo admin.
            trainingTemplate.ensureTemplateUsers(provider.transactionRunner(RuntimeMode.SANDBOX))
        }
    }

    private suspend fun resetTrainingScratch() {
        provider.resetTrainingDatabase()
        trainingTemplate.resetFromTemplate(provider.transactionRunner(RuntimeMode.SANDBOX))
    }

    companion object {
        const val MODE_FILE_NAME = "runtime-mode.properties"
        const val DEVICE_CONFIG_FILE_NAME = "device.properties"
        const val LOCAL_SETTINGS_FILE_NAME = "local-settings.properties"

        // Above the 10 s printer write timeout, so a ticket being printed can finish.
        const val SHUTDOWN_TIMEOUT_MILLIS = 15_000L
    }
}

// Every POS operation for one mode, wired the way Mobile builds them from a single PosLocalStore.
class DesktopOperations(provider: DesktopDatabaseProvider, settings: LocalSettings, val mode: RuntimeMode) {
    val runner: DesktopTransactionRunner = provider.transactionRunner(mode)
    val authenticate = DesktopAuthenticateUser(provider, mode)
    val openShift = DesktopOpenShift(runner)
    val confirmSale = DesktopConfirmSale(runner, settings)
    val cancelCashSale = DesktopCancelCashSale(runner)
    val recordInventoryMovement = DesktopRecordInventoryMovement(runner)
    val submitCashCount = DesktopSubmitCashCount(runner)
    val rejectCashCount = DesktopRejectCashCount(runner)
    val requestTicketReprint = DesktopRequestTicketReprint(runner)
    val recordCashWithdrawal = DesktopRecordCashWithdrawal(runner, authenticate)
    val approveShiftClose = DesktopApproveShiftClose(runner, authenticate)
}
