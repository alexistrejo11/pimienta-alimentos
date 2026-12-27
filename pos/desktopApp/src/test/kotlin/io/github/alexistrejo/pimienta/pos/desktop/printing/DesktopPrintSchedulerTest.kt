package io.github.alexistrejo.pimienta.pos.desktop.printing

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

// Real-time checks with millisecond delays standing in for the 30 s follow-up and backoff.
class DesktopPrintSchedulerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    private suspend fun awaitCount(counter: AtomicInteger, expected: Int) = withTimeout(5_000) {
        while (counter.get() < expected) delay(5)
    }

    @Test
    fun enqueueDrainsNowAndOnceMoreAfterTheFollowUpDelay() = runBlocking {
        val passes = AtomicInteger()
        val scheduler = DesktopPrintScheduler(scope, { passes.incrementAndGet(); PrintDrain.IDLE }, followUpDelayMillis = 60)

        scheduler.enqueuePrint()
        awaitCount(passes, 1)
        // KEEP: a second enqueue before the follow-up runs does not add another follow-up.
        scheduler.enqueuePrint()
        awaitCount(passes, 3)
        delay(250)
        assertEquals(3, passes.get())
    }

    @Test
    fun followUpBacksOffWhileTheLinkIsDownAndStopsOnceTheQueueDrains() = runBlocking {
        val times = ConcurrentLinkedQueue<Long>()
        // Immediate pass, then follow-up passes: down, down, down, drained.
        val outcomes = ArrayDeque(listOf(PrintDrain.RETRY_LATER, PrintDrain.RETRY_LATER, PrintDrain.RETRY_LATER, PrintDrain.RETRY_LATER, PrintDrain.IDLE))
        val passes = AtomicInteger()
        val scheduler = DesktopPrintScheduler(
            scope,
            {
                times += System.nanoTime()
                passes.incrementAndGet()
                synchronized(outcomes) { outcomes.removeFirstOrNull() } ?: PrintDrain.IDLE
            },
            followUpDelayMillis = 10,
            initialBackoffMillis = 40,
            maxBackoffMillis = 100,
        )

        scheduler.enqueuePrint()
        awaitCount(passes, 5)
        delay(300)
        assertEquals(5, passes.get())
        val gaps = times.toList().zipWithNext { a, b -> (b - a) / 1_000_000 }
        assertTrue("first retry after ~40 ms, was $gaps", gaps[1] >= 40)
        assertTrue("second retry after ~80 ms, was $gaps", gaps[2] >= 80)
        assertTrue("third retry capped at ~100 ms, was $gaps", gaps[3] in 100..1_000)
    }

    @Test
    fun unexpectedExceptionKeepsRetrying() = runBlocking {
        val passes = AtomicInteger()
        val scheduler = DesktopPrintScheduler(
            scope,
            {
                if (passes.incrementAndGet() <= 2) throw IllegalStateException("database closed")
                PrintDrain.IDLE
            },
            followUpDelayMillis = 10,
            initialBackoffMillis = 20,
        )

        scheduler.enqueuePrint()
        awaitCount(passes, 3)
    }

    @Test
    fun passesNeverOverlap() = runBlocking {
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val passes = AtomicInteger()
        val scheduler = DesktopPrintScheduler(
            scope,
            {
                maxActive.accumulateAndGet(active.incrementAndGet(), ::maxOf)
                delay(20)
                active.decrementAndGet()
                passes.incrementAndGet()
                PrintDrain.IDLE
            },
            followUpDelayMillis = 0,
        )

        repeat(5) { scheduler.enqueuePrint() }
        awaitCount(passes, 6)
        assertEquals(1, maxActive.get())
    }

    @Test
    fun cancelStopsTheFollowUpAndAPendingAfterLinkEnqueue() = runBlocking {
        val passes = AtomicInteger()
        val scheduler = DesktopPrintScheduler(
            scope,
            { passes.incrementAndGet(); PrintDrain.RETRY_LATER },
            followUpDelayMillis = 30,
            initialBackoffMillis = 30,
            linkSettleMillis = 30,
        )

        scheduler.enqueuePrint()
        awaitCount(passes, 1)
        scheduler.enqueuePrintAfterLink()
        scheduler.cancelPrint()
        delay(250)
        assertEquals(1, passes.get())

        scheduler.enqueuePrintAfterLink()
        awaitCount(passes, 2)
        scheduler.cancelPrint()
    }
}
