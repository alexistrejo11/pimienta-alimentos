package io.github.alexistrejo.pimienta.pos.app

import android.app.Application
import android.content.Context
import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.data.local.PosDatabase
import io.github.alexistrejo.pimienta.pos.data.local.PosDatabaseProvider
import io.github.alexistrejo.pimienta.pos.data.local.PosLocalPreferences
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.seed.TrainingBootstrapImporter
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceCredentials
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceSession
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.Executors

// Owns the two isolated Room databases and starts only the services for the active mode.
class PosApplication : Application() {
    lateinit var databaseProvider: PosDatabaseProvider
        private set

    val database: PosDatabase
        get() = databaseProvider.database()

    // One device API session per process, shared by the UI, the sync pipeline, and workers.
    val deviceSession: DeviceSession by lazy { DeviceSession(DeviceCredentials(this)) }

    // Device-local operational toggles backed by SharedPreferences on Android.
    val localSettings: LocalSettings by lazy { PosLocalPreferences(this) }

    // Platform background scheduler for sync and print draining.
    val taskScheduler: TaskScheduler by lazy { AndroidTaskScheduler(this) }

    // Signals when a cold-start training wipe/import has finished (or is not needed).
    private val trainingReady = CompletableDeferred<Unit>()

    override fun onCreate() {
        super.onCreate()
        databaseProvider = PosDatabaseProvider(this)
        when (databaseProvider.modes.mode()) {
            RuntimeMode.SANDBOX -> {
                taskScheduler.cancelSync()
                taskScheduler.cancelPrint()
                // Room cannot run on the main thread; bootstrap off-UI then open printers.
                Executors.newSingleThreadExecutor().execute {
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

    // Blocks until sandbox bootstrap is safe to read (no-op in production).
    suspend fun awaitActiveDatabaseReady() {
        if (databaseProvider.modes.mode() == RuntimeMode.SANDBOX) {
            trainingReady.await()
        }
    }

    fun enterTrainingMode() {
        databaseProvider.modes.setMode(RuntimeMode.SANDBOX)
        taskScheduler.cancelSync()
        taskScheduler.cancelPrint()
        resetTrainingScratch()
        taskScheduler.enqueuePrint()
        if (!trainingReady.isCompleted) trainingReady.complete(Unit)
    }

    fun exitTrainingMode() {
        databaseProvider.modes.setMode(RuntimeMode.PRODUCTION)
        taskScheduler.cancelPrint()
        wipeTrainingScratch()
        taskScheduler.enqueueSync()
        taskScheduler.enqueuePrint()
    }

    fun resetTrainingPlayground() {
        if (databaseProvider.modes.mode() != RuntimeMode.SANDBOX) return
        taskScheduler.cancelPrint()
        resetTrainingScratch()
        taskScheduler.enqueuePrint()
    }

    private fun ensureTrainingScratchInitialized() {
        val trainingDbFile = getDatabasePath(PosDatabaseProvider.TRAINING_DB_NAME)
        if (!trainingDbFile.exists()) {
            resetTrainingScratch()
        } else {
            // Keep playground sales, but pick up new template users such as the demo admin.
            TrainingBootstrapImporter(this).ensureTemplateUsers(databaseProvider.database())
        }
    }

    private fun resetTrainingScratch() {
        val database = databaseProvider.resetTrainingDatabase()
        TrainingBootstrapImporter(this).resetFromTemplate(database)
    }

    private fun wipeTrainingScratch() {
        databaseProvider.resetTrainingDatabase()
    }
}

// Fallback for contexts without PosApplication (tests, isolated components).
private val fallbackLock = Any()
private var fallbackProvider: PosDatabaseProvider? = null

/**
 * Returns the provider owned by the process.
 * Workers and the sync pipeline must reuse it: a second Room instance over the same file
 * writes fine but never invalidates the Flows the UI is collecting.
 */
fun Context.posDatabaseProvider(): PosDatabaseProvider =
    (applicationContext as? PosApplication)?.databaseProvider
        ?: synchronized(fallbackLock) {
            fallbackProvider ?: PosDatabaseProvider(applicationContext).also { fallbackProvider = it }
        }

/** Returns the process-wide task scheduler for sync and print draining. */
fun Context.taskScheduler(): TaskScheduler =
    (applicationContext as? PosApplication)?.taskScheduler ?: AndroidTaskScheduler(applicationContext)

private var fallbackSession: DeviceSession? = null

/** Returns the process-wide device session; callers must not construct their own. */
fun Context.deviceSession(): DeviceSession =
    (applicationContext as? PosApplication)?.deviceSession
        ?: synchronized(fallbackLock) {
            fallbackSession ?: DeviceSession(DeviceCredentials(applicationContext)).also { fallbackSession = it }
        }
