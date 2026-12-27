package io.github.alexistrejo.pimienta.pos.desktop.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

// Real-time scheduler checks with millisecond intervals standing in for 30 s backoff and 15 min period.
class DesktopSyncSchedulerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    private suspend fun awaitCount(counter: AtomicInteger, expected: Int) = withTimeout(5_000) {
        while (counter.get() < expected) delay(5)
    }

    @Test
    fun enqueueRunsImmediatelyAndThenWaitsForThePeriod() = runBlocking {
        val runs = AtomicInteger()
        val scheduler = DesktopSyncScheduler(scope, { runs.incrementAndGet(); DesktopSyncOutcome.SUCCESS }, periodicMillis = 60_000)

        scheduler.enqueueSync()
        awaitCount(runs, 1)
        delay(150)
        assertEquals(1, runs.get())

        // A new enqueue does not wait for the period.
        scheduler.enqueueSync()
        awaitCount(runs, 2)
        scheduler.cancelSync()
    }

    @Test
    fun retryBacksOffExponentiallyAndRecoversToThePeriod() = runBlocking {
        val times = ConcurrentLinkedQueue<Long>()
        val outcomes = ArrayDeque(listOf(DesktopSyncOutcome.RETRY, DesktopSyncOutcome.RETRY, DesktopSyncOutcome.RETRY, DesktopSyncOutcome.SUCCESS))
        val runs = AtomicInteger()
        val scheduler = DesktopSyncScheduler(
            scope,
            {
                times += System.nanoTime()
                runs.incrementAndGet()
                synchronized(outcomes) { outcomes.removeFirstOrNull() } ?: DesktopSyncOutcome.SUCCESS
            },
            periodicMillis = 60_000,
            initialBackoffMillis = 40,
            maxBackoffMillis = 100,
        )

        scheduler.enqueueSync()
        awaitCount(runs, 4)
        delay(200)
        assertEquals(4, runs.get())
        val gaps = times.toList().zipWithNext { a, b -> (b - a) / 1_000_000 }
        assertTrue("first retry after ~40 ms, was $gaps", gaps[0] >= 40)
        assertTrue("second retry after ~80 ms, was $gaps", gaps[1] >= 80)
        assertTrue("third retry capped at ~100 ms, was $gaps", gaps[2] in 100..1_000)
        scheduler.cancelSync()
    }

    @Test
    fun unexpectedExceptionIsRetriedInsteadOfStoppingTheLoop() = runBlocking {
        val runs = AtomicInteger()
        val scheduler = DesktopSyncScheduler(
            scope,
            {
                if (runs.incrementAndGet() == 1) throw IllegalStateException("keyring locked")
                DesktopSyncOutcome.SUCCESS
            },
            periodicMillis = 60_000,
            initialBackoffMillis = 20,
        )

        scheduler.enqueueSync()
        awaitCount(runs, 2)
        scheduler.cancelSync()
    }

    @Test
    fun cancelFromInsideARunStopsTheLoopUntilTheNextEnqueue() = runBlocking {
        val runs = AtomicInteger()
        lateinit var scheduler: DesktopSyncScheduler
        scheduler = DesktopSyncScheduler(
            scope,
            {
                // Mirrors the pipeline's reenrollment reset calling cancelSync() mid-run.
                if (runs.incrementAndGet() == 1) scheduler.cancelSync()
                DesktopSyncOutcome.FAILURE
            },
            periodicMillis = 30,
        )

        scheduler.enqueueSync()
        awaitCount(runs, 1)
        delay(200)
        assertEquals(1, runs.get())

        scheduler.enqueueSync()
        awaitCount(runs, 2)
        scheduler.cancelSync()
    }
}
