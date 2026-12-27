package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.DiscountMode
import io.github.alexistrejo.pimienta.pos.domain.Folios
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleDiscountDraft
import io.github.alexistrejo.pimienta.pos.domain.SaleLineType
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.formatOpenAmountProductName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DesktopConfirmSaleTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    private fun newOperationId() = UUID.randomUUID().toString()

    // Seeds the catalog and opens the device shift, returning both for the sale under test.
    private suspend fun DesktopUseCaseFixture.openShift(stockless: Boolean = false): Shift {
        seed(stockless = stockless)
        return DesktopOpenShift(runner)("u-1", 50_000L)!!
    }

    private fun DesktopUseCaseFixture.confirmSale() = DesktopConfirmSale(runner, settings)

    @Test
    fun cashSaleWritesTheWholeBundleInOneTransaction() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val operationId = newOperationId()
            val lines = listOf(it.catalogLine(it.agua, 2), it.catalogLine(it.sandwich, 1))

            val sale = it.confirmSale()(operationId, shift.id, lines, PaymentMethod.CASH, 10_000L).getOrThrow()

            assertEquals(operationId, sale.id)
            assertEquals(Folios.sale("C1", shift.id, 1), sale.folio)
            assertEquals(6_500L, sale.totalCentavos)
            assertEquals(3_500L, sale.changeCentavos)
            val operations = it.db.operationsDao()
            val storedLines = operations.listSaleLines(operationId)
            assertEquals(2, storedLines.size)
            assertEquals(800L, storedLines.first { line -> line.productId == "prod-agua" }.unitCostCentavos)
            assertEquals(6_500L, operations.listPayments(operationId).single().amountCentavos)

            val saleEvent = it.db.syncAndPrintDao().listOutboxEvents().single { event -> event.type == "SALE_CONFIRMED" }
            assertEquals(2L, saleEvent.sequence)
            assertEquals(operationId, saleEvent.aggregateId)
            assertEquals(shift.id, saleEvent.shiftId)
            val movement = operations.listInventoryMovements("prod-agua").single()
            assertEquals(-2, movement.quantityDelta)
            assertEquals(saleEvent.id, movement.syncEventId)
            assertTrue(operations.listInventoryMovements("prod-sandwich").isEmpty())
            // Like Mobile, the product row is not edited; current stock derives from centralStock + movements.
            assertEquals("24", it.db.catalogDao().findProductById("prod-agua")?.stock)

            val products = listOf(it.agua, it.sandwich).associateBy { product -> product.id }
            val linesInCartOrder = listOf("prod-agua", "prod-sandwich").map { id -> storedLines.single { line -> line.productId == id } }
            val expectedPayload = DesktopOutboxPayloads.saleConfirmed(
                operations.findSaleById(operationId)!!, linesInCartOrder, operations.listPayments(operationId).single(), null, products,
            )
            assertEquals(expectedPayload, saleEvent.payloadJson)
            assertEquals("SALE", it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").single().documentType)
            assertEquals(2L, operations.findShiftById(shift.id)?.nextFolioNumber)
            assertEquals(3L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun kitchenFilterSkipsTicketForBarcodedGoodsAndKicksDrawerOnlyForCash() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            it.settings.kitchenFilter = true
            val confirm = it.confirmSale()
            val barcoded = listOf(it.catalogLine(it.agua, 1))

            confirm(newOperationId(), shift.id, barcoded, PaymentMethod.EXTERNAL_CARD_MP, 0L).getOrThrow()
            assertEquals(0, it.db.syncAndPrintDao().countPrintJobs())

            confirm(newOperationId(), shift.id, barcoded, PaymentMethod.CASH, 2_000L).getOrThrow()
            assertEquals("DRAWER_KICK", it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").single().documentType)
        }
    }

    @Test
    fun courtesyWithManagerDiscountStoresDiscountAndZeroPayment() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val operationId = newOperationId()
            val discount = SaleDiscountDraft(3_500L, "Cortesía dirección", it.manager, DiscountMode.FULL_COURTESY)

            val sale = it.confirmSale()(
                operationId, shift.id, listOf(it.catalogLine(it.sandwich, 1)), PaymentMethod.CORTESIA, 0L, discount,
            ).getOrThrow()

            assertEquals(0L, sale.totalCentavos)
            assertEquals(3_500L, sale.discountCentavos)
            assertEquals(0L, it.db.operationsDao().listPayments(operationId).single().amountCentavos)
            val event = it.db.syncAndPrintDao().listOutboxEvents().single { e -> e.type == "SALE_CONFIRMED" }
            assertTrue(event.payloadJson.orEmpty().contains("\"mode\":\"FULL_COURTESY\""))
        }
    }

    @Test
    fun openAmountSaleWritesNoInventoryMovement() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val line = CartLine(
                productId = null,
                name = formatOpenAmountProductName("Bebidas"),
                category = "Bebidas",
                unitPriceCentavos = 1_250L,
                stockPolicy = "NOT_CONTROLLED",
                quantity = 1,
                lineType = SaleLineType.OPEN_AMOUNT,
            )

            it.confirmSale()(newOperationId(), shift.id, listOf(line), PaymentMethod.CASH, 1_300L).getOrThrow()

            assertEquals(0L, it.rowCounts().getValue("inventory_movement"))
        }
    }

    @Test
    fun stocklessPolicyWritesNoInventoryMovement() = runBlocking {
        fixture().use {
            val shift = it.openShift(stockless = true)

            it.confirmSale()(newOperationId(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 3_000L).getOrThrow()

            assertEquals(0L, it.rowCounts().getValue("inventory_movement"))
        }
    }

    @Test
    fun insufficientControlledStockStillSellsAndDeductsBelowZeroLikeMobile() = runBlocking {
        fixture().use {
            val shift = it.openShift()

            it.confirmSale()(newOperationId(), shift.id, listOf(it.catalogLine(it.galleta, 3)), PaymentMethod.CASH, 5_000L).getOrThrow()

            val movement = it.db.operationsDao().listInventoryMovements("prod-galleta").single()
            assertEquals(-3, movement.quantityDelta)
            val product = it.db.catalogDao().findProductById("prod-galleta")!!
            assertEquals(-2, product.centralStock.toInt() + movement.quantityDelta)
        }
    }

    @Test
    fun unavailableProductIsRejectedBeforeAnyWrite() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val before = it.rowCounts()

            val result = it.confirmSale()(newOperationId(), shift.id, listOf(it.catalogLine(it.retirado, 1)), PaymentMethod.CASH, 1_000L)

            assertTrue(result.isFailure)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun insufficientCashIsRejectedWithoutWritingOrAdvancingCounters() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val before = it.rowCounts()

            val result = it.confirmSale()(newOperationId(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 1_000L)

            assertEquals("El efectivo recibido es menor al total.", result.exceptionOrNull()?.message)
            assertEquals(before, it.rowCounts())
            assertEquals(1L, it.db.operationsDao().findShiftById(shift.id)?.nextFolioNumber)
            assertEquals(2L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun closedShiftIsRejected() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            it.runner.write { operationsDao().updateShiftStatus(shift.id, "CLOSED") }
            val before = it.rowCounts()

            val result = it.confirmSale()(newOperationId(), shift.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.CASH, 2_000L)

            assertEquals(DesktopConfirmSale.SHIFT_INACTIVE_MESSAGE, result.exceptionOrNull()?.message)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun cartErrorsAreReportedBeforeAnInactiveShiftLikeMobile() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            it.runner.write { operationsDao().updateShiftStatus(shift.id, "CLOSED") }

            val result = it.confirmSale()(newOperationId(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 1_000L)

            assertEquals("El efectivo recibido es menor al total.", result.exceptionOrNull()?.message)
        }
    }

    @Test
    fun staleShiftIdIsRejectedEvenWhenAnotherShiftIsOpen() = runBlocking {
        fixture().use {
            it.openShift()
            val before = it.rowCounts()

            val result = it.confirmSale()(newOperationId(), "stale-shift", listOf(it.catalogLine(it.agua, 1)), PaymentMethod.CASH, 2_000L)

            assertEquals(DesktopConfirmSale.SHIFT_INACTIVE_MESSAGE, result.exceptionOrNull()?.message)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun failureInAnyLaterWriteRollsBackTheWholeSale() = runBlocking {
        for (table in listOf("inventory_movement", "outbox_event", "print_job")) {
            fixture().use {
                val shift = it.openShift()
                it.abortInsertsInto(table)
                val before = it.rowCounts()

                try {
                    it.confirmSale()(newOperationId(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 3_000L)
                    fail("Expected SQLite abort from trigger on $table")
                } catch (e: Exception) {
                    assertTrue("Expected trigger abort on $table, got: ${e.message}", e.message.orEmpty().contains("forced"))
                }

                assertEquals("Rows after failure on $table", before, it.rowCounts())
                assertEquals(1L, it.db.operationsDao().findShiftById(shift.id)?.nextFolioNumber)
                assertEquals(2L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
            }
        }
    }

    @Test
    fun concurrentSalesGetDistinctFoliosAndSequences() = runBlocking {
        fixture().use { f ->
            val shift = f.openShift()
            val confirm = f.confirmSale()
            val lines = listOf(f.catalogLine(f.sandwich, 1))
            val sales = (1..5).map {
                async(Dispatchers.Default) { confirm(newOperationId(), shift.id, lines, PaymentMethod.CASH, 3_500L).getOrThrow() }
            }.awaitAll()

            assertEquals((1L..5L).map { n -> Folios.sale("C1", shift.id, n) }.toSet(), sales.map(Sale::folio).toSet())
            val sequences = f.db.syncAndPrintDao().listOutboxEvents().map { event -> event.sequence }
            assertEquals((1L..6L).toList(), sequences)
            assertEquals(6L, f.db.operationsDao().findShiftById(shift.id)?.nextFolioNumber)
        }
    }

    @Test
    fun retryWithSameOperationIdReturnsTheSameSaleWithoutDuplicating() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val confirm = it.confirmSale()
            val operationId = newOperationId()
            val lines = listOf(it.catalogLine(it.agua, 2))

            val first = confirm(operationId, shift.id, lines, PaymentMethod.CASH, 3_000L).getOrThrow()
            val afterFirst = it.rowCounts()
            val retry = confirm(operationId, shift.id, lines, PaymentMethod.CASH, 3_000L).getOrThrow()

            assertEquals(first, retry)
            assertEquals(afterFirst, it.rowCounts())
            assertEquals(2L, it.db.operationsDao().findShiftById(shift.id)?.nextFolioNumber)
            assertEquals(3L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun concurrentRetriesOfOneOperationWriteOnce() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val confirm = it.confirmSale()
            val operationId = newOperationId()
            val lines = listOf(it.catalogLine(it.agua, 1))

            val results = (1..8).map {
                async(Dispatchers.Default) { confirm(operationId, shift.id, lines, PaymentMethod.CASH, 2_000L).getOrThrow() }
            }.awaitAll()

            assertEquals(1, results.toSet().size)
            assertEquals(1L, it.rowCounts().getValue("sale"))
            assertEquals(1, it.db.syncAndPrintDao().listOutboxEventsByStatus("PENDING").count { e -> e.type == "SALE_CONFIRMED" })
        }
    }

    @Test
    fun reusingAnOperationIdForADifferentCartIsRejected() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val confirm = it.confirmSale()
            val operationId = newOperationId()
            confirm(operationId, shift.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.CASH, 2_000L).getOrThrow()
            val before = it.rowCounts()

            val result = confirm(operationId, shift.id, listOf(it.catalogLine(it.agua, 3)), PaymentMethod.CASH, 5_000L)

            assertEquals(DesktopConfirmSale.OPERATION_REUSED_MESSAGE, result.exceptionOrNull()?.message)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun nonCanonicalOperationIdIsRejected() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val confirm = it.confirmSale()
            val lines = listOf(it.catalogLine(it.agua, 1))

            for (bad in listOf("", "venta-1", UUID.randomUUID().toString().uppercase())) {
                val result = confirm(bad, shift.id, lines, PaymentMethod.CASH, 2_000L)
                assertEquals(DesktopConfirmSale.INVALID_OPERATION_MESSAGE, result.exceptionOrNull()?.message)
            }
            assertEquals(0L, it.rowCounts().getValue("sale"))
        }
    }

    @Test
    fun saleIsRecoverableAfterCancellationLeftTheOutcomeUnknown() = runBlocking {
        fixture().use {
            val shift = it.openShift()
            val operationId = newOperationId()
            val lines = listOf(it.catalogLine(it.agua, 2))
            val insideTransaction = CountDownLatch(1)
            val release = CountDownLatch(1)
            // The clock runs inside write; blocking it lets the test cancel the caller mid-transaction.
            val slowConfirm = DesktopConfirmSale(it.runner, it.settings, clock = {
                insideTransaction.countDown()
                release.await(5, TimeUnit.SECONDS)
                2_000L
            })
            var callerResult: Result<Sale>? = null

            // Hopping dispatchers makes the result delivery cancellable, so the cancelled caller loses it.
            val caller = launch(Dispatchers.Default) {
                callerResult = withContext(Dispatchers.IO) {
                    slowConfirm(operationId, shift.id, lines, PaymentMethod.CASH, 3_000L)
                }
            }
            assertTrue(insideTransaction.await(5, TimeUnit.SECONDS))
            caller.cancel()
            release.countDown()
            caller.join()

            assertTrue(caller.isCancelled)
            assertNull("Caller never learned the outcome", callerResult)
            val confirm = it.confirmSale()
            val recovered = confirm.findConfirmed(operationId)
            assertNotNull(recovered)
            val retried = confirm(operationId, shift.id, lines, PaymentMethod.CASH, 3_000L).getOrThrow()
            assertEquals(recovered, retried)
            assertEquals(1L, it.rowCounts().getValue("sale"))
            assertNull(confirm.findConfirmed(newOperationId()))
        }
    }
}
