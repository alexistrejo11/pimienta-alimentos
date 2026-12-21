package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopOpenShiftTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    @Test
    fun opensShiftEnqueuesShiftOpenedAndPersistsAfterReopen() = runBlocking {
        val fixture = fixture()
        val shift = fixture.use {
            it.seed()
            val shift = DesktopOpenShift(it.runner, clock = { 1_000L })("u-1", 50_000L)!!

            assertEquals("OPEN", shift.status)
            assertEquals("dev-1", shift.deviceId)
            assertEquals("site-1", shift.siteId)
            assertEquals(1L, shift.nextFolioNumber)
            val event = it.db.syncAndPrintDao().listOutboxEvents().single()
            assertEquals("SHIFT_OPENED", event.type)
            assertEquals(shift.id, event.aggregateId)
            assertEquals(1L, event.sequence)
            assertEquals("dev-1", event.deviceId)
            assertEquals("site-1", event.siteId)
            assertEquals(shift.id, event.shiftId)
            val stored = it.db.operationsDao().findShiftById(shift.id)!!
            assertEquals(DesktopOutboxPayloads.shiftOpened(stored), event.payloadJson)
            assertEquals(2L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
            shift
        }

        val reopened = DesktopPosDatabase.open(fixture.dbPath)
        try {
            assertEquals(shift.id, reopened.operationsDao().openShift("dev-1")?.id)
            assertEquals(1, reopened.syncAndPrintDao().countOutboxEvents())
        } finally {
            reopened.close()
        }
    }

    @Test
    fun returnsTheAlreadyOpenShiftWithoutNewEvent() = runBlocking {
        fixture().use {
            it.seed()
            val openShift = DesktopOpenShift(it.runner)
            val first = openShift("u-1", 50_000L)!!
            val second = openShift("u-2", 10_000L)!!

            assertEquals(first, second)
            assertEquals(1, it.db.operationsDao().countShifts())
            assertEquals(1, it.db.syncAndPrintDao().countOutboxEvents())
            assertEquals(2L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun concurrentCallsCreateOneShiftOneEventAndOneSequenceStep() = runBlocking {
        fixture().use {
            it.seed()
            val openShift = DesktopOpenShift(it.runner)
            val results = (1..8).map { idx ->
                async(Dispatchers.Default) { openShift("u-$idx", 50_000L) }
            }.awaitAll()

            assertEquals(1, results.map { shift -> shift!!.id }.toSet().size)
            assertEquals(1, it.db.operationsDao().countShifts())
            assertEquals(1, it.db.syncAndPrintDao().countOutboxEvents())
            assertEquals(2L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun returnsNullAndWritesNothingWithoutDevice() = runBlocking {
        fixture().use {
            it.seed(withDevice = false)
            val before = it.rowCounts()

            assertNull(DesktopOpenShift(it.runner)("u-1", 50_000L))
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun usesSiteRowWhenDeviceHasNoSite() = runBlocking {
        fixture().use {
            it.seed(deviceSiteId = null)
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)

            assertNotNull(shift)
            assertEquals("site-1", shift!!.siteId)
        }
    }

    @Test
    fun returnsAnyOpenShiftEvenFromAnotherDeviceIdLikeMobile() = runBlocking {
        fixture().use {
            it.seed()
            val previous = ShiftEntity("old-shift", "old-dev", "site-1", "u-0", 10_000L, 1_000L, "OPEN", 4)
            it.runner.write { operationsDao().insertShift(previous) }
            val before = it.rowCounts()

            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)

            assertEquals("old-shift", shift?.id)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun returnsOpenShiftWithoutDeviceRowLikeMobile() = runBlocking {
        fixture().use {
            it.seed(withDevice = false)
            val previous = ShiftEntity("old-shift", "old-dev", "site-1", "u-0", 10_000L, 1_000L, "OPEN", 1)
            it.runner.write { operationsDao().insertShift(previous) }

            assertEquals("old-shift", DesktopOpenShift(it.runner)("u-1", 50_000L)?.id)
            assertEquals(1, it.db.operationsDao().countShifts())
        }
    }

    @Test
    fun returnsNullAndWritesNothingWithoutAnySite() = runBlocking {
        fixture().use {
            it.seed(deviceSiteId = null, withSite = false)
            val before = it.rowCounts()

            assertNull(DesktopOpenShift(it.runner)("u-1", 50_000L))
            assertEquals(before, it.rowCounts())
        }
    }
}
