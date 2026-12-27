package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopCashCountUseCasesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    @Test
    fun submitCashCountPersistsAttemptAndQueuesEvent() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!

            val attempt = DesktopSubmitCashCount(it.runner)(shift, 61_500L, "total=61500")

            assertNotNull(attempt)
            assertEquals("SUBMITTED", attempt!!.status)
            assertEquals(61_500L, attempt.totalCentavos)
            val event = it.db.syncAndPrintDao().listOutboxEvents().single { e -> e.type == "CASH_COUNT_SUBMITTED" }
            assertEquals(attempt.id, event.aggregateId)
            assertEquals(2L, event.sequence)
            assertEquals(3L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun submitCashCountWithoutDeviceStillStoresAttemptLikeMobile() = runBlocking {
        fixture().use {
            it.seed(withDevice = false)
            val shiftEntity = ShiftEntity("s-1", "dev-1", "site-1", "u-1", 50_000L, 1_000L, "OPEN", 1)
            it.runner.write { operationsDao().insertShift(shiftEntity) }

            val attempt = DesktopSubmitCashCount(it.runner)(shiftEntity.toDomain(), 50_000L, "total=50000")

            assertNotNull(attempt)
            assertEquals(1, it.db.operationsDao().listCashCountAttempts("s-1").size)
            assertEquals(0, it.db.syncAndPrintDao().countOutboxEvents())
        }
    }

    @Test
    fun submitRejectsNegativeTotalOrInactiveShift() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val before = it.rowCounts()
            val submit = DesktopSubmitCashCount(it.runner)

            assertNull(submit(shift, -1L, "total=-1"))
            assertNull(submit(shift.copy(id = "stale"), 10_000L, "total=10000"))
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun rejectCashCountUpdatesStatusAndTrimmedNoteWithoutOutboxEvent() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 60_000L, "total=60000")!!
            val reject = DesktopRejectCashCount(it.runner)

            assertFalse(reject(attempt.id, "   "))
            assertTrue(reject(attempt.id, "  Faltan monedas  "))

            val updated = it.db.operationsDao().listCashCountAttempts(shift.id).single()
            assertEquals("REJECTED", updated.status)
            assertEquals("Faltan monedas", updated.note)
            assertEquals(2, it.db.syncAndPrintDao().countOutboxEvents())
        }
    }

    @Test
    fun failureInOutboxRollsBackSubmittedCount() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            it.abortInsertsInto("outbox_event")
            val before = it.rowCounts()

            try {
                DesktopSubmitCashCount(it.runner)(shift, 60_000L, "total=60000")
                fail("Expected SQLite abort")
            } catch (e: Exception) {
                assertTrue(e.message.orEmpty().contains("forced"))
            }

            assertEquals(before, it.rowCounts())
        }
    }
}
