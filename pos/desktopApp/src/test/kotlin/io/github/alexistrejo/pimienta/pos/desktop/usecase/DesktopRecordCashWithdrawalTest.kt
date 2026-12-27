package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.domain.Folios
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopRecordCashWithdrawalTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pin1234Hash = "3383b6e47c9df8a2ff5f39fc976ddf7ae2591fa84434bb58594eef7a45981354"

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
    fun recordsWithdrawalWithFolioOutboxAndPrintJob() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)
            val record = DesktopRecordCashWithdrawal(it.runner, auth, clock = { 5_000L })

            val withdrawal = record(shift, 20_000L, "m-1", "1234")

            assertNotNull(withdrawal)
            assertEquals(Folios.withdrawal("C1", shift.id, 2L), withdrawal!!.folio)
            assertEquals(20_000L, withdrawal.amountCentavos)
            assertEquals("m-1", withdrawal.authorizedByUserId)
            val event = it.db.syncAndPrintDao().listOutboxEvents().single { e -> e.type == "CASH_WITHDRAWAL_RECORDED" }
            assertEquals(2L, event.sequence)
            assertEquals(withdrawal.id, event.aggregateId)
            val job = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").single()
            assertEquals("CASH_WITHDRAWAL", job.documentType)
            assertEquals(withdrawal.id, job.saleId)
            assertEquals(3L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun rejectsInvalidAmountWrongPinUnauthorizedRoleAndInactiveShift() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)
            val record = DesktopRecordCashWithdrawal(it.runner, auth)
            val before = it.rowCounts()

            assertNull(record(shift, 0L, "m-1", "1234"))
            assertNull(record(shift, -100L, "m-1", "1234"))
            assertNull(record(shift, 10_000L, "m-1", "9999"))
            assertNull(record(shift, 10_000L, "c-1", "1234"))
            assertNull(record(shift.copy(id = "stale"), 10_000L, "m-1", "1234"))
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun rejectsRepeatedTapWithinWindowEvenConcurrently() = runBlocking {
        fixture().use { f ->
            f.seed()
            f.seedUsers()
            val shift = DesktopOpenShift(f.runner)("u-1", 50_000L)!!
            val auth = DesktopAuthenticateUser(f.provider, RuntimeMode.SANDBOX)
            val record = DesktopRecordCashWithdrawal(f.runner, auth, clock = { 10_000L })

            val results = (1..6).map {
                async(Dispatchers.Default) { record(shift, 15_000L, "m-1", "1234") }
            }.awaitAll()

            assertEquals(1, results.count { it != null })
            assertEquals(1L, f.rowCounts().getValue("cash_withdrawal"))
        }
    }

    @Test
    fun failureInPrintJobRollsBackWithdrawalAndOutbox() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            it.abortInsertsInto("print_job")
            val before = it.rowCounts()
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)

            try {
                DesktopRecordCashWithdrawal(it.runner, auth)(shift, 10_000L, "m-1", "1234")
                fail("Expected SQLite abort")
            } catch (e: Exception) {
                assertTrue(e.message.orEmpty().contains("forced"))
            }

            assertEquals(before, it.rowCounts())
            assertEquals(2L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }
}
