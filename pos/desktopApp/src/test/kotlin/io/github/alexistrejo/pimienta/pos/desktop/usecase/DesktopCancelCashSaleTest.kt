package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.Shift
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

class DesktopCancelCashSaleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val admin = LocalUser("a-1", "Admin Demo", "ADMIN", "hash", true)
    private val cashier = LocalUser("c-1", "Cajero Demo", "CASHIER", "hash", true)

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    private suspend fun DesktopUseCaseFixture.openShiftAndSell(
        method: PaymentMethod = PaymentMethod.CASH,
        stockless: Boolean = false,
    ): Pair<Shift, Sale> {
        seed(stockless = stockless)
        val shift = DesktopOpenShift(runner)("u-1", 50_000L)!!
        val lines = listOf(catalogLine(agua, 2), catalogLine(sandwich, 1))
        val sale = DesktopConfirmSale(runner, settings)(
            UUID.randomUUID().toString(), shift.id, lines, method, 10_000L,
        ).getOrThrow()
        return shift to sale
    }

    @Test
    fun cancelsCashSaleReturnsControlledStockAndQueuesEvent() = runBlocking {
        fixture().use {
            val (shift, sale) = it.openShiftAndSell()

            assertTrue(DesktopCancelCashSale(it.runner)(sale, admin, "  Cobro duplicado  "))

            val operations = it.db.operationsDao()
            assertEquals("CANCELLED", operations.findSaleById(sale.id)?.status)
            assertEquals(1L, it.rowCounts().getValue("sale_cancellation"))
            val cancelEvent = it.db.syncAndPrintDao().listOutboxEvents().single { e -> e.type == "SALE_CANCELLED" }
            assertEquals(3L, cancelEvent.sequence)
            assertEquals(sale.id, cancelEvent.aggregateId)
            assertEquals(shift.id, cancelEvent.shiftId)
            assertTrue(cancelEvent.payloadJson.orEmpty().contains("\"reason\":\"Cobro duplicado\""))

            val aguaMovements = operations.listInventoryMovements("prod-agua")
            val reversal = aguaMovements.single { m -> m.movementType == "SALE_CANCELLATION" }
            assertEquals(2, reversal.quantityDelta)
            assertEquals(cancelEvent.id, reversal.syncEventId)
            assertTrue(operations.listInventoryMovements("prod-sandwich").isEmpty())
            assertEquals(4L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun stocklessPolicyCancelsWithoutReversalMovements() = runBlocking {
        fixture().use {
            val (_, sale) = it.openShiftAndSell(stockless = true)

            assertTrue(DesktopCancelCashSale(it.runner)(sale, admin, "Error"))

            assertEquals("CANCELLED", it.db.operationsDao().findSaleById(sale.id)?.status)
            assertEquals(0L, it.rowCounts().getValue("inventory_movement"))
        }
    }

    @Test
    fun rejectsNonAdminNonCashOrBlankReasonWithoutWriting() = runBlocking {
        fixture().use {
            val (_, cashSale) = it.openShiftAndSell(PaymentMethod.CASH)
            val before = it.rowCounts()
            val cancel = DesktopCancelCashSale(it.runner)

            assertFalse(cancel(cashSale, cashier, "Error"))
            assertFalse(cancel(cashSale, it.manager, "Error"))
            assertFalse(cancel(cashSale, admin, "   "))
            assertEquals(before, it.rowCounts())
        }
        fixture().use {
            val (_, cardSale) = it.openShiftAndSell(PaymentMethod.EXTERNAL_CARD_MP)
            val before = it.rowCounts()

            assertFalse(DesktopCancelCashSale(it.runner)(cardSale, admin, "Error"))
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun rejectsClosedShiftAndRepeatedCancellation() = runBlocking {
        fixture().use {
            val (shift, sale) = it.openShiftAndSell()
            it.runner.write { operationsDao().updateShiftStatus(shift.id, "CLOSED") }
            val before = it.rowCounts()

            assertFalse(DesktopCancelCashSale(it.runner)(sale, admin, "Error"))
            assertEquals(before, it.rowCounts())
        }
        fixture().use {
            val (_, sale) = it.openShiftAndSell()
            val cancel = DesktopCancelCashSale(it.runner)
            assertTrue(cancel(sale, admin, "Primera"))
            val afterFirst = it.rowCounts()

            // Even with a stale Sale DTO still marked CONFIRMED, a second call must not cancel twice.
            assertFalse(cancel(sale, admin, "Segunda"))
            assertEquals(afterFirst, it.rowCounts())
        }
    }

    @Test
    fun concurrentCancellationsSucceedOnce() = runBlocking {
        fixture().use { f ->
            val (_, sale) = f.openShiftAndSell()
            val cancel = DesktopCancelCashSale(f.runner)

            val results = (1..8).map {
                async(Dispatchers.Default) { cancel(sale, admin, "Duplicado") }
            }.awaitAll()

            assertEquals(1, results.count { it })
            assertEquals(1L, f.rowCounts().getValue("sale_cancellation"))
            assertEquals(1, f.db.syncAndPrintDao().listOutboxEvents().count { e -> e.type == "SALE_CANCELLED" })
        }
    }

    @Test
    fun failureInOutboxRollsBackCancellationAndStockReversal() = runBlocking {
        fixture().use {
            val (_, sale) = it.openShiftAndSell()
            it.abortInsertsInto("outbox_event")
            val before = it.rowCounts()

            try {
                DesktopCancelCashSale(it.runner)(sale, admin, "Fallo")
                fail("Expected SQLite abort")
            } catch (e: Exception) {
                assertTrue(e.message.orEmpty().contains("forced"))
            }

            assertEquals("CONFIRMED", it.db.operationsDao().findSaleById(sale.id)?.status)
            assertEquals(before, it.rowCounts())
            assertEquals(3L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }
}
