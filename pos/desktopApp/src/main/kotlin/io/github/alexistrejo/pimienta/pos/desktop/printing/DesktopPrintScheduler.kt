package io.github.alexistrejo.pimienta.pos.desktop.printing

import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.sync.DesktopSyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

// One drain pass, like Mobile PrintWorker.doWork: up to 50 jobs, stopping on an empty queue or a dead link.
// Printer and mode are resolved per pass so a newly saved printer or a mode switch applies on the next pass.
suspend fun drainPrintQueue(
    provider: DesktopDatabaseProvider,
    preferences: DesktopPrinterPreferences,
    maxJobs: Int = MAX_JOBS_PER_PASS,
): PrintDrain {
    val mode = provider.modes.mode()
    val printer = DesktopPrinterFactory.create(preferences.target(), mode)
    return drainPrintQueue(DesktopPrintJobProcessor(provider.database(mode), printer), maxJobs)
}

internal suspend fun drainPrintQueue(processor: DesktopPrintJobProcessor, maxJobs: Int = MAX_JOBS_PER_PASS): PrintDrain {
    repeat(maxJobs) {
        when (processor.processNext()) {
            PrintDrain.IDLE -> return PrintDrain.IDLE
            PrintDrain.DONE -> Unit
            PrintDrain.RETRY_LATER -> return PrintDrain.RETRY_LATER
        }
    }
    return PrintDrain.DONE
}

private const val MAX_JOBS_PER_PASS = 50

/**
 * Desktop replacement for Mobile PrintWorker + WorkManager:
 *  - [enqueuePrint] drains now, and keeps a single follow-up (KEEP) that drains again after 30 s;
 *  - the follow-up retries with exponential backoff from 30 s (capped at 5 h) while the link stays down,
 *    and ends once a pass empties the queue or completes its 50 jobs;
 *  - [enqueuePrintAfterLink] waits for a just-paired serial link to settle;
 *  - [cancelPrint] stops pending drains before the training database is reset.
 * Passes are serialized so the immediate drain and the follow-up never print the same queue concurrently.
 */
class DesktopPrintScheduler(
    private val scope: CoroutineScope,
    private val drain: suspend () -> PrintDrain,
    private val followUpDelayMillis: Long = TimeUnit.SECONDS.toMillis(30),
    private val initialBackoffMillis: Long = TimeUnit.SECONDS.toMillis(30),
    private val maxBackoffMillis: Long = TimeUnit.HOURS.toMillis(5),
    private val linkSettleMillis: Long = 1_000L,
) {
    private val lock = Any()
    private val passes = Mutex()
    private val immediate = mutableSetOf<Job>()
    private var followUp: Job? = null

    fun enqueuePrint() {
        synchronized(lock) {
            track(scope.launch { runPass() })
            if (followUp?.isActive != true) followUp = scope.launch { followUpLoop() }
        }
    }

    fun enqueuePrintAfterLink() {
        synchronized(lock) {
            track(
                scope.launch {
                    delay(linkSettleMillis)
                    enqueuePrint()
                },
            )
        }
    }

    fun cancelPrint() {
        synchronized(lock) {
            immediate.toList().forEach { it.cancel() }
            immediate.clear()
            followUp?.cancel()
            followUp = null
        }
    }

    private fun track(job: Job) {
        immediate += job
        job.invokeOnCompletion { synchronized(lock) { immediate -= job } }
    }

    private suspend fun followUpLoop() {
        delay(followUpDelayMillis)
        var failedAttempts = 0
        while (runPass() == PrintDrain.RETRY_LATER) {
            failedAttempts++
            delay(backoffMillis(failedAttempts))
        }
    }

    private suspend fun runPass(): PrintDrain = passes.withLock {
        try {
            drain()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // An unexpected failure (database closed during a mode switch) must not drop the retry.
            PrintDrain.RETRY_LATER
        }
    }

    private fun backoffMillis(attempt: Int): Long {
        val shift = minOf(attempt - 1, 30)
        return minOf(maxBackoffMillis, initialBackoffMillis shl shift).coerceAtLeast(initialBackoffMillis)
    }
}

// TaskScheduler for Desktop use cases: sync and print run in-process instead of through WorkManager.
class DesktopTaskScheduler(
    private val sync: DesktopSyncScheduler,
    private val print: DesktopPrintScheduler,
) : TaskScheduler {
    override fun enqueueSync() = sync.enqueueSync()

    override fun cancelSync() = sync.cancelSync()

    override fun enqueuePrint() = print.enqueuePrint()

    override fun enqueuePrintAfterLink() = print.enqueuePrintAfterLink()

    override fun cancelPrint() = print.cancelPrint()
}
