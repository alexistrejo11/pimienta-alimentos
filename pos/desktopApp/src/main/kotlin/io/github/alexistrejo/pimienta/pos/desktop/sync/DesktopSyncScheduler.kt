package io.github.alexistrejo.pimienta.pos.desktop.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Desktop replacement for Mobile SyncWorker + WorkManager:
 *  - [enqueueSync] runs a sync now (REPLACE: it also cuts short a pending retry wait);
 *  - RETRY waits with exponential backoff from 30 s, like BackoffPolicy.EXPONENTIAL (WorkManager caps at 5 h);
 *  - otherwise the next run happens after the 15-minute periodic interval;
 *  - [cancelSync] stops the loop (reenrollment), and only a new [enqueueSync] restarts it.
 * WorkManager's network constraint has no Desktop equivalent: an offline run simply returns RETRY.
 */
class DesktopSyncScheduler(
    private val scope: CoroutineScope,
    private val runSync: suspend () -> DesktopSyncOutcome,
    private val periodicMillis: Long = TimeUnit.MINUTES.toMillis(15),
    private val initialBackoffMillis: Long = TimeUnit.SECONDS.toMillis(30),
    private val maxBackoffMillis: Long = TimeUnit.HOURS.toMillis(5),
) {
    private val lock = Any()
    private var job: Job? = null
    private var trigger = Channel<Unit>(Channel.CONFLATED)

    fun enqueueSync() {
        synchronized(lock) {
            if (job?.isActive != true) {
                trigger = Channel(Channel.CONFLATED)
                val signals = trigger
                job = scope.launch { loop(signals) }
            }
            trigger.trySend(Unit)
        }
    }

    fun cancelSync() {
        synchronized(lock) {
            job?.cancel()
            job = null
        }
    }

    private suspend fun loop(signals: Channel<Unit>) {
        var failedAttempts = 0
        var waitMillis = periodicMillis
        while (true) {
            // Wakes on an explicit enqueue or when the wait elapses, whichever comes first.
            withTimeoutOrNull(waitMillis) { signals.receive() }
            val outcome = try {
                runSync()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // An unexpected failure (for example the OS keyring) must not stop background sync.
                DesktopSyncOutcome.RETRY
            }
            waitMillis = if (outcome == DesktopSyncOutcome.RETRY) {
                failedAttempts++
                backoffMillis(failedAttempts)
            } else {
                failedAttempts = 0
                periodicMillis
            }
        }
    }

    private fun backoffMillis(attempt: Int): Long {
        val shift = minOf(attempt - 1, 30)
        return minOf(maxBackoffMillis, initialBackoffMillis shl shift).coerceAtLeast(initialBackoffMillis)
    }
}
