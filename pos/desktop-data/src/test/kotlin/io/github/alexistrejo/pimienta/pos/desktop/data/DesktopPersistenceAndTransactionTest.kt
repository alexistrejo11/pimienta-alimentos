package io.github.alexistrejo.pimienta.pos.desktop.data

import androidx.room.execSQL
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeModeStore
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.BootstrapEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PaymentEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleCancellationEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleDiscountEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftCloseEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.TelemetryEventEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path

class DesktopPersistenceAndTransactionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryRuntimeModeStore(private var current: RuntimeMode = RuntimeMode.SANDBOX) : RuntimeModeStore {
        override fun mode(): RuntimeMode = current
        override fun setMode(mode: RuntimeMode) {
            current = mode
        }
    }

    private class TestBusinessException(message: String) : RuntimeException(message)

    private fun tempDir(): Path = tempFolder.newFolder().toPath()

    // Upper bound for awaiting a Flow emission; a healthy run receives it in milliseconds.
    private val emissionTimeoutMillis = 5_000L

    // Counts rows per table in ALL_TABLES through a reader connection.
    private suspend fun rowCounts(db: DesktopPosDatabase): Map<String, Long> =
        DesktopPosDatabase.ALL_TABLES.associateWith { table ->
            db.useReaderConnection { connection ->
                connection.usePrepared("SELECT COUNT(*) FROM `$table`") { statement ->
                    statement.step()
                    statement.getLong(0)
                }
            }
        }

    // Inserts exactly one row into each of the 21 tables, tagging ids so databases stay distinguishable.
    private suspend fun DesktopPosDatabase.seedEveryTable(tag: String) {
        catalogDao().upsertSite(SiteEntity("site-$tag", "Sede $tag", "Calle 1", "MXN"))
        catalogDao().upsertProducts(
            listOf(ProductEntity("prod-$tag", "SKU-$tag", null, "Café", "Bebidas", "PZA", "25.00", "10.00", true, "10", "1", "CONTROLLED", null)),
        )
        catalogDao().upsertCategories(listOf(CatalogCategoryEntity("site-$tag", "Bebidas")))
        catalogDao().upsertPolicy(
            PosPolicyEntity(
                siteId = "site-$tag",
                allowNegativeStock = false,
                allowOpenProducts = true,
                defaultNegativeStockLimit = null,
                staleCatalogWarnHours = 24,
                staleCatalogBlockHours = 72,
                openAmountCategoriesJson = "[]",
            ),
        )
        catalogDao().upsertBootstrap(BootstrapEntity("snap-$tag", 1, 1_000L))
        userAndDeviceDao().upsertUsers(listOf(LocalUserEntity("u-$tag", "Cajero", "CASHIER", "hash", true)))
        userAndDeviceDao().upsertDevice(DeviceEntity("dev-$tag", "Caja 1", "C1", nextEventSequence = 1L))
        operationsDao().insertShift(ShiftEntity("shift-$tag", "dev-$tag", "site-$tag", "u-$tag", 50_000L, 1_000L, "OPEN", 1L))
        operationsDao().insertSale(
            SaleEntity("sale-$tag", "C1-$tag", "shift-$tag", "u-$tag", 2_500L, 0L, 2_500L, "CASH", 3_000L, 500L, 2_000L),
        )
        operationsDao().insertSaleLines(
            listOf(SaleLineEntity("line-$tag", "sale-$tag", "prod-$tag", "Café", "Bebidas", 1, 2_500L, 2_500L, "CONTROLLED")),
        )
        operationsDao().insertPayment(PaymentEntity("pay-$tag", "sale-$tag", "CASH", 2_500L))
        operationsDao().insertSaleDiscount(SaleDiscountEntity("disc-$tag", "sale-$tag", 0L, "Prueba", "m-$tag", "MANAGER", 2_000L))
        operationsDao().insertSaleCancellation(
            SaleCancellationEntity("cancel-$tag", "sale-$tag", "shift-$tag", "Prueba", "m-$tag", "MANAGER", 3_000L),
        )
        operationsDao().insertCashWithdrawal(
            CashWithdrawalEntity("wd-$tag", "R-$tag", "shift-$tag", "u-$tag", 10_000L, "Resguardo", "m-$tag", "MANAGER", 4_000L),
        )
        operationsDao().insertInventoryMovements(listOf(InventoryMovementEntity("mov-$tag", "sale-$tag", "prod-$tag", -1, 2_000L)))
        operationsDao().insertCashCountAttempt(
            CashCountAttemptEntity("count-$tag", "shift-$tag", "u-$tag", 50_000L, "{}", "SUBMITTED", null, 5_000L),
        )
        operationsDao().insertShiftClose(ShiftCloseEntity("close-$tag", "shift-$tag", 50_000L, 50_000L, 0L, "m-$tag", 6_000L))
        syncAndPrintDao().insertOutboxEvent(OutboxEventEntity("evt-$tag", 1L, "SALE_CONFIRMED", "sale-$tag", "PENDING", 2_000L))
        syncAndPrintDao().upsertSyncState(SyncStateEntity())
        syncAndPrintDao().insertTelemetryEvent(
            TelemetryEventEntity(id = "tel-$tag", eventType = "APP_START", level = "INFO", message = "ok", occurredAtEpochMillis = 1_000L),
        )
        syncAndPrintDao().insertPrintJob(PrintJobEntity("pj-$tag", "sale-$tag", "PENDING", false, 2_000L))
    }

    @Test
    fun persistsAcrossCloseAndReopen() = runBlocking {
        val dbPath = tempDir().resolve("reopen.db")
        val first = DesktopPosDatabase.open(dbPath)
        try {
            DesktopTransactionRunner(first).write {
                catalogDao().upsertSite(SiteEntity("site-1", "Sede Norte", "Calle 1", "MXN"))
            }
        } finally {
            first.close()
        }

        val reopened = DesktopPosDatabase.open(dbPath)
        try {
            val site = reopened.catalogDao().currentSite()
            assertNotNull(site)
            assertEquals("Sede Norte", site?.name)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun runnerBindsDaosToItsOwnDatabaseEvenIfModeChangesAfterResolution() = runBlocking {
        val modes = InMemoryRuntimeModeStore(RuntimeMode.PRODUCTION)
        val provider = DesktopDatabaseProvider(modes = modes, dataDir = tempDir())
        try {
            val productionRunner = provider.transactionRunner()
            assertSame(provider.database(RuntimeMode.PRODUCTION), productionRunner.database)

            modes.setMode(RuntimeMode.SANDBOX)

            productionRunner.write {
                assertSame(productionRunner.database, this)
                catalogDao().upsertSite(SiteEntity("site-prod", "Producción", "Av. Principal", "MXN"))
            }

            assertEquals("Producción", provider.database(RuntimeMode.PRODUCTION).catalogDao().currentSite()?.name)
            assertNull(provider.database(RuntimeMode.SANDBOX).catalogDao().currentSite())
            assertSame(provider.database(RuntimeMode.SANDBOX), provider.transactionRunner().database)
        } finally {
            provider.close()
        }
    }

    @Test
    fun trainingResetClearsEveryTableAndLeavesProductionIntact() = runBlocking {
        val provider = DesktopDatabaseProvider(modes = InMemoryRuntimeModeStore(), dataDir = tempDir())
        try {
            provider.transactionRunner(RuntimeMode.PRODUCTION).write { seedEveryTable("prod") }
            provider.transactionRunner(RuntimeMode.SANDBOX).write { seedEveryTable("train") }

            val allOnes = DesktopPosDatabase.ALL_TABLES.associateWith { 1L }
            assertEquals(allOnes, rowCounts(provider.database(RuntimeMode.PRODUCTION)))
            assertEquals(allOnes, rowCounts(provider.database(RuntimeMode.SANDBOX)))

            val trainingBefore = provider.database(RuntimeMode.SANDBOX)
            val trainingAfter = provider.resetTrainingDatabase()

            assertSame(trainingBefore, trainingAfter)
            assertEquals(DesktopPosDatabase.ALL_TABLES.associateWith { 0L }, rowCounts(trainingAfter))
            assertEquals(allOnes, rowCounts(provider.database(RuntimeMode.PRODUCTION)))
            assertEquals("Sede prod", provider.database(RuntimeMode.PRODUCTION).catalogDao().currentSite()?.name)
        } finally {
            provider.close()
        }
    }

    @Test
    fun commitsSaleBundleAtomically() = runBlocking {
        val db = DesktopPosDatabase.open(tempDir().resolve("commit.db"))
        val runner = DesktopTransactionRunner(db)
        try {
            runner.write {
                userAndDeviceDao().upsertDevice(DeviceEntity("dev-1", "Caja 1", "C1", nextEventSequence = 1L))
                operationsDao().insertShift(
                    ShiftEntity("shift-1", "dev-1", "site-1", "u-1", 50_000L, 1_000L, "OPEN", nextFolioNumber = 1L),
                )
            }

            val saleId = runner.write {
                val device = userAndDeviceDao().currentDevice()!!
                val shift = operationsDao().openShift("dev-1")!!
                operationsDao().insertSale(
                    SaleEntity("sale-1", "C1-0001", shift.id, "u-1", 2_500L, 0L, 2_500L, "CASH", 3_000L, 500L, 2_000L),
                )
                operationsDao().insertSaleLines(
                    listOf(SaleLineEntity("line-1", "sale-1", "prod-1", "Café", "Bebidas", 1, 2_500L, 2_500L, "NONE")),
                )
                operationsDao().insertPayment(PaymentEntity("pay-1", "sale-1", "CASH", 2_500L))
                syncAndPrintDao().insertOutboxEvent(
                    OutboxEventEntity("evt-1", device.nextEventSequence, "SALE_CONFIRMED", "sale-1", "PENDING", 2_000L),
                )
                syncAndPrintDao().insertPrintJob(PrintJobEntity("pj-1", "sale-1", "PENDING", false, 2_000L))
                operationsDao().updateShiftNextFolio(shift.id, shift.nextFolioNumber + 1)
                userAndDeviceDao().updateNextEventSequence(device.id, device.nextEventSequence + 1)
                "sale-1"
            }

            assertEquals("sale-1", saleId)
            assertNotNull(db.operationsDao().findSaleById("sale-1"))
            assertEquals(1, db.operationsDao().listSaleLines("sale-1").size)
            assertEquals(1, db.operationsDao().listPayments("sale-1").size)
            assertEquals(1, db.syncAndPrintDao().countOutboxEvents())
            assertEquals(1, db.syncAndPrintDao().countPrintJobs())
            assertEquals(2L, db.operationsDao().openShift("dev-1")?.nextFolioNumber)
            assertEquals(2L, db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        } finally {
            db.close()
        }
    }

    @Test
    fun rollsBackEverythingAndPropagatesOriginalException() = runBlocking {
        val db = DesktopPosDatabase.open(tempDir().resolve("rollback.db"))
        val runner = DesktopTransactionRunner(db)
        try {
            runner.write {
                userAndDeviceDao().upsertDevice(DeviceEntity("dev-1", "Caja 1", "C1", nextEventSequence = 1L))
                operationsDao().insertShift(
                    ShiftEntity("shift-1", "dev-1", "site-1", "u-1", 50_000L, 1_000L, "OPEN", nextFolioNumber = 1L),
                )
            }

            val expected = TestBusinessException("simulated failure after writes")
            try {
                runner.write {
                    operationsDao().insertSale(
                        SaleEntity("sale-fail", "C1-0001", "shift-1", "u-1", 1_000L, 0L, 1_000L, "CASH", 1_000L, 0L, 2_000L),
                    )
                    operationsDao().updateShiftNextFolio("shift-1", 2L)
                    userAndDeviceDao().updateNextEventSequence("dev-1", 2L)
                    throw expected
                }
                fail("Expected TestBusinessException")
            } catch (thrown: TestBusinessException) {
                assertSame(expected, thrown)
            }

            assertNull(db.operationsDao().findSaleById("sale-fail"))
            assertEquals(1L, db.operationsDao().openShift("dev-1")?.nextFolioNumber)
            assertEquals(1L, db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        } finally {
            db.close()
        }
    }

    @Test
    fun rollsBackAllWritesWhenSqliteTriggerAbortsLastTable() = runBlocking {
        val db = DesktopPosDatabase.open(tempDir().resolve("trigger-abort.db"))
        val runner = DesktopTransactionRunner(db)
        try {
            runner.write {
                userAndDeviceDao().upsertDevice(DeviceEntity("dev-1", "Caja 1", "C1", nextEventSequence = 1L))
            }
            db.useWriterConnection { conn ->
                conn.execSQL(
                    "CREATE TEMP TRIGGER fail_outbox BEFORE INSERT ON outbox_event BEGIN SELECT RAISE(ABORT, 'forced'); END",
                )
            }

            try {
                runner.write {
                    operationsDao().insertSale(
                        SaleEntity("sale-t", "C1-0001", "shift-1", "u-1", 1_000L, 0L, 1_000L, "CASH", 1_000L, 0L, 2_000L),
                    )
                    userAndDeviceDao().updateNextEventSequence("dev-1", 2L)
                    syncAndPrintDao().insertOutboxEvent(
                        OutboxEventEntity("evt-t", 1L, "SALE_CONFIRMED", "sale-t", "PENDING", 2_000L),
                    )
                }
                fail("Expected SQLite abort")
            } catch (e: Exception) {
                assertTrue("Expected trigger abort, got: ${e.message}", e.message.orEmpty().contains("forced"))
            }

            assertNull(db.operationsDao().findSaleById("sale-t"))
            assertEquals(0, db.syncAndPrintDao().countOutboxEvents())
            assertEquals(1L, db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        } finally {
            db.close()
        }
    }

    @Test
    fun rejectsNestedTransactionsAndRollsBackOuterWrite() = runBlocking {
        val db = DesktopPosDatabase.open(tempDir().resolve("nested.db"))
        val runner = DesktopTransactionRunner(db)
        try {
            try {
                runner.write {
                    catalogDao().upsertSite(SiteEntity("site-1", "Outer", "Addr", "MXN"))
                    runner.write {
                        catalogDao().upsertSite(SiteEntity("site-2", "Inner", "Addr", "MXN"))
                    }
                }
                fail("Expected IllegalStateException on nested transaction")
            } catch (e: IllegalStateException) {
                assertTrue(e.message.orEmpty().contains("Nested transactions"))
            }

            assertNull(db.catalogDao().currentSite())
        } finally {
            db.close()
        }
    }

    @Test
    fun serializesConcurrentCheckThenInsertUnderImmediateLock() = runBlocking {
        val db = DesktopPosDatabase.open(tempDir().resolve("concurrent.db"))
        val runner = DesktopTransactionRunner(db)
        try {
            val results = (1..8).map { idx ->
                async(Dispatchers.Default) {
                    runner.write {
                        val existing = operationsDao().openShift("dev-1")
                        if (existing == null) {
                            operationsDao().insertShift(
                                ShiftEntity("shift-$idx", "dev-1", "site-1", "u-1", 10_000L, 1_000L, "OPEN", 1L),
                            )
                            true
                        } else {
                            false
                        }
                    }
                }
            }.awaitAll()

            assertEquals(1, results.count { it })
            assertEquals(1, db.operationsDao().countShifts())
        } finally {
            db.close()
        }
    }

    @Test
    fun completesTransactionUnderNonCancellableWhenCallerIsCancelled() = runBlocking {
        val db = DesktopPosDatabase.open(tempDir().resolve("non-cancellable.db"))
        val runner = DesktopTransactionRunner(db)
        try {
            val job = launch(Dispatchers.Default) {
                runner.write {
                    catalogDao().upsertSite(SiteEntity("site-1", "Before Delay", "Addr", "MXN"))
                    delay(100)
                    catalogDao().upsertSite(SiteEntity("site-1", "Completed", "Addr", "MXN"))
                }
            }
            delay(30)
            job.cancelAndJoin()

            assertEquals("Completed", db.catalogDao().currentSite()?.name)
        } finally {
            db.close()
        }
    }

    @Test
    fun activeFlowCollectorReceivesCommittedWrite() = runBlocking {
        val db = DesktopPosDatabase.open(tempDir().resolve("flow.db"))
        val runner = DesktopTransactionRunner(db)
        val emissions = Channel<Int>(Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            db.syncAndPrintDao().observePendingOutboxCount().collect { emissions.send(it) }
        }
        try {
            // The initial emission arrives after Room installs its tracking triggers, so the collector is live.
            assertEquals(0, withTimeout(emissionTimeoutMillis) { emissions.receive() })

            runner.write {
                syncAndPrintDao().insertOutboxEvent(
                    OutboxEventEntity("evt-1", 1L, "SHIFT_OPENED", "shift-1", "PENDING", 1_000L),
                )
            }

            assertEquals(1, withTimeout(emissionTimeoutMillis) { emissions.receive() })
        } finally {
            collector.cancelAndJoin()
            db.close()
        }
    }

    @Test
    fun activeFlowCollectorObservesTrainingReset() = runBlocking {
        val provider = DesktopDatabaseProvider(modes = InMemoryRuntimeModeStore(), dataDir = tempDir())
        provider.transactionRunner(RuntimeMode.SANDBOX).write {
            catalogDao().upsertSite(SiteEntity("site-train", "Capacitación", "Demo", "MXN"))
        }
        val emissions = Channel<SiteEntity?>(Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            provider.database(RuntimeMode.SANDBOX).catalogDao().observeSite().collect { emissions.send(it) }
        }
        try {
            assertEquals("Capacitación", withTimeout(emissionTimeoutMillis) { emissions.receive() }?.name)

            provider.resetTrainingDatabase()

            assertNull(withTimeout(emissionTimeoutMillis) { emissions.receive() })
        } finally {
            collector.cancelAndJoin()
            provider.close()
        }
    }
}
