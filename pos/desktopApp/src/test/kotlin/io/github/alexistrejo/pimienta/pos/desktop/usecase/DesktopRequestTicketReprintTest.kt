package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

class DesktopRequestTicketReprintTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    @Test
    fun queuesDuplicateJobForGivenDocument() = runBlocking {
        fixture().use {
            DesktopRequestTicketReprint(it.runner)("doc-1", "CASH_WITHDRAWAL")

            val job = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").single()
            assertEquals("doc-1", job.saleId)
            assertEquals("CASH_WITHDRAWAL", job.documentType)
            assertTrue(job.duplicate)
        }
    }

    @Test
    fun latestTicketReprintsNewestSaleAndReturnsNullWhenNone() = runBlocking {
        fixture().use {
            it.seed()
            val reprint = DesktopRequestTicketReprint(it.runner)
            assertNull(reprint.latestTicket())

            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            assertNull(reprint.latestTicket())

            var now = 1_000L
            val confirm = DesktopConfirmSale(it.runner, it.settings, clock = { now += 1_000L; now })
            confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.CASH, 2_000L).getOrThrow()
            val second = confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.sandwich, 1)), PaymentMethod.CASH, 5_000L).getOrThrow()

            assertEquals(second.folio, reprint.latestTicket())
            val duplicates = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").filter { job -> job.duplicate }
            assertEquals(1, duplicates.size)
            assertEquals(second.id, duplicates.single().saleId)
            assertEquals("SALE", duplicates.single().documentType)
        }
    }
}
