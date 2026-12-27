package io.github.alexistrejo.pimienta.pos.desktop.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Blind count, rejection, approval, and restore behavior of ShiftCloseHolder against in-memory ports (Mobile ShiftCloseHolderTest).
class ShiftCloseHolderTest {

    private val ops = FakeShiftCloseOperations()
    private val scheduler = RecordingScheduler()

    private fun holder(scope: CoroutineScope, restored: String? = null) = ShiftCloseHolder(
        shift = testShift,
        ops = ops,
        scheduler = scheduler,
        scope = scope,
        io = Dispatchers.Unconfined,
        restored = restored,
    )

    @Test
    fun submitThenApproveSealsShiftAndSchedulesPrintAndSync() = holderTest { scope ->
        val close = holder(scope)
        close.refresh()
        assertNotNull(close.state.value.breakdown)

        close.setCount("500")
        close.submit()
        settle()
        assertEquals(CountStage.VALIDATION, close.state.value.stage)
        assertEquals("count-1", close.state.value.attemptId)
        assertEquals(1, scheduler.syncs)

        close.requestPin()
        close.approve(testManager, "1234")
        settle()

        val state = close.state.value
        assertEquals(CountStage.COMPLETED, state.stage)
        assertFalse(state.pinRequested)
        assertFalse(state.working)
        assertEquals(1, ops.approved)
        assertEquals(1, scheduler.prints)
        assertEquals(2, scheduler.syncs)
    }

    @Test
    fun invalidCountIsRejectedWithoutSaving() = holderTest { scope ->
        val close = holder(scope)
        close.setCount("abc")

        close.submit()
        settle()

        assertEquals(CountStage.COUNTING, close.state.value.stage)
        assertEquals("Captura un conteo válido.", close.state.value.message)
        assertTrue(ops.attempts.isEmpty())
    }

    @Test
    fun rejectionNeedsReasonAndReturnsToCounting() = holderTest { scope ->
        val close = holder(scope)
        close.setCount("500")
        close.submit()
        settle()

        assertFalse(close.reject("  "))
        assertTrue(ops.rejected.isEmpty())

        assertTrue(close.reject("Faltan monedas"))
        settle()

        val state = close.state.value
        assertEquals(CountStage.COUNTING, state.stage)
        assertEquals("", state.count)
        assertNull(state.attempt)
        assertEquals(listOf("count-1" to "Faltan monedas"), ops.rejected)
    }

    @Test
    fun failedApprovalKeepsValidationAndSkipsScheduler() = holderTest { scope ->
        ops.approveFailure = "PIN inválido"
        val close = holder(scope)
        close.setCount("500")
        close.submit()
        settle()

        close.approve(testManager, "0000")
        settle()

        assertEquals(CountStage.VALIDATION, close.state.value.stage)
        assertEquals("PIN inválido", close.state.value.message)
        assertEquals(0, scheduler.prints)
    }

    @Test
    fun restoredValidationReloadsAttemptById() = holderTest { scope ->
        val original = holder(scope)
        original.setCount("500")
        original.setPrintSummaryTicket(false)
        original.submit()
        settle()

        val restored = holder(scope, original.snapshot())
        assertNull(restored.state.value.attempt)
        restored.refresh()

        val state = restored.state.value
        assertEquals(CountStage.VALIDATION, state.stage)
        assertEquals("count-1", state.attempt?.id)
        assertFalse(state.printSummaryTicket)
    }
}
