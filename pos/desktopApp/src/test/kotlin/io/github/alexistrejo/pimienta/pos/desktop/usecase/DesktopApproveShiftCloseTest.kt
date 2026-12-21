package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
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

class DesktopApproveShiftCloseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pin1234Hash = "3383b6e47c9df8a2ff5f39fc976ddf7ae2591fa84434bb58594eef7a45981354"
    private val manager = LocalUser("m-1", "Gerente", "MANAGER", pin1234Hash, true)
    private val cashier = LocalUser("c-1", "Cajero", "CASHIER", pin1234Hash, true)

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    private suspend fun DesktopUseCaseFixture.seedUsers() {
        runner.write {
            userAndDeviceDao().upsertUsers(
                listOf(
                    LocalUserEntity("m-1", "Gerente", "MANAGER", pin1234Hash, active = true),
                    LocalUserEntity("c-1", "Cajero", "CASHIER", pin1234Hash, active = true),
                ),
            )
        }
    }

    @Test
    fun sealsShiftComputesExpectedCashApprovesCountAndQueuesOutboxAndPrint() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val confirm = DesktopConfirmSale(it.runner, it.settings)
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)

            // Cash sale (+3,000), card sale (does not add to expected cash), withdrawal (-10,000) -> expected 43,000.
            confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 5_000L).getOrThrow()
            confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.sandwich, 1)), PaymentMethod.EXTERNAL_CARD_MP, 0L).getOrThrow()
            DesktopRecordCashWithdrawal(it.runner, auth)(shift, 10_000L, "m-1", "1234")!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 42_500L, "total=42500")!!

            val result = DesktopApproveShiftClose(it.runner, auth)(shift, attempt, manager, "1234", printTicket = true)

            assertEquals(Result.success(true), result)
            val operations = it.db.operationsDao()
            assertEquals("CLOSED", operations.findShiftById(shift.id)?.status)
            assertEquals("APPROVED", operations.listCashCountAttempts(shift.id).single().status)
            val close = operations.findShiftClose(shift.id)
            assertNotNull(close)
            assertEquals(43_000L, close!!.expectedCashCentavos)
            assertEquals(42_500L, close.countedCashCentavos)
            assertEquals(-500L, close.differenceCentavos)

            val event = it.db.syncAndPrintDao().listOutboxEvents().single { e -> e.type == "SHIFT_CLOSED" }
            assertEquals(close.id, event.aggregateId)
            val printJobs = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING")
            assertTrue(printJobs.any { job -> job.documentType == "SHIFT_CLOSE" && job.saleId == close.id })
        }
    }

    @Test
    fun respectsPrintTicketFalse() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 50_000L, "total=50000")!!
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)

            assertEquals(Result.success(true), DesktopApproveShiftClose(it.runner, auth)(shift, attempt, manager, "1234", printTicket = false))
            assertEquals(0, it.db.syncAndPrintDao().countPrintJobs())
        }
    }

    @Test
    fun rejectsWrongPinUnauthorizedRoleAndClosedShiftWithoutWriting() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 50_000L, "total=50000")!!
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)
            val approve = DesktopApproveShiftClose(it.runner, auth)
            val before = it.rowCounts()

            assertTrue(approve(shift, attempt, cashier, "1234").isFailure)
            assertEquals(ShiftCloseRules.wrongPinMessage(manager), approve(shift, attempt, manager, "9999").exceptionOrNull()?.message)
            assertEquals(ShiftCloseRules.SEAL_FAILED_MESSAGE, approve(shift.copy(id = "stale"), attempt, manager, "1234").exceptionOrNull()?.message)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun failureInPrintJobRollsBackShiftClose() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 50_000L, "total=50000")!!
            it.abortInsertsInto("print_job")
            val before = it.rowCounts()
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)

            val result = DesktopApproveShiftClose(it.runner, auth)(shift, attempt, manager, "1234", printTicket = true)

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("forced"))
            assertEquals("OPEN", it.db.operationsDao().findShiftById(shift.id)?.status)
            assertEquals("SUBMITTED", it.db.operationsDao().listCashCountAttempts(shift.id).single().status)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun cancellationBeforeCommitPropagatesAndLeavesShiftOpen() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 50_000L, "total=50000")!!
            val approve = DesktopApproveShiftClose(it.runner, DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX))
            val before = it.rowCounts()
            var returned: Result<Boolean>? = null

            // The caller is already cancelled, so the first suspension (the PIN lookup) aborts before any write.
            val thrown = runCatching {
                coroutineScope {
                    cancel()
                    returned = approve(shift, attempt, manager, "1234")
                }
            }.exceptionOrNull()

            assertTrue("Cancellation must propagate, got $thrown", thrown is CancellationException)
            assertNull("No business result may be reported", returned)
            assertEquals("OPEN", it.db.operationsDao().findShiftById(shift.id)?.status)
            assertEquals("SUBMITTED", it.db.operationsDao().listCashCountAttempts(shift.id).single().status)
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun cancellationAfterCommitPropagatesWithoutReportingABusinessFailure() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 50_000L, "total=50000")!!
            val insideTransaction = CountDownLatch(1)
            val release = CountDownLatch(1)
            // The clock runs inside write; blocking it lets the test cancel the caller mid-transaction.
            val approve = DesktopApproveShiftClose(
                it.runner,
                DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX),
                clock = {
                    insideTransaction.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    9_000L
                },
            )
            var useCaseResult: Result<Boolean>? = null
            var callerResult: Result<Boolean>? = null

            // Hopping dispatchers makes the result delivery cancellable, so the cancelled caller loses it.
            val caller = launch(Dispatchers.Default) {
                callerResult = withContext(Dispatchers.IO) {
                    approve(shift, attempt, manager, "1234").also { r -> useCaseResult = r }
                }
            }
            assertTrue(insideTransaction.await(5, TimeUnit.SECONDS))
            caller.cancel()
            release.countDown()
            caller.join()

            assertTrue(caller.isCancelled)
            assertNull("Caller never learned the outcome", callerResult)
            assertEquals("The seal committed, so no failure may be reported", Result.success(true), useCaseResult)
            assertEquals("CLOSED", it.db.operationsDao().findShiftById(shift.id)?.status)
            assertEquals("APPROVED", it.db.operationsDao().listCashCountAttempts(shift.id).single().status)
            assertNotNull(it.db.operationsDao().findShiftClose(shift.id))
            assertEquals(1, it.db.syncAndPrintDao().listOutboxEvents().count { e -> e.type == "SHIFT_CLOSED" })
        }
    }
}
