package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopOperations
import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopPosRepository
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopUseCaseFixture
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.Shift
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

// Manager panel reads and actions through the real repository and a file-backed Desktop database.
class ManagerHolderDatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val admin = LocalUser("a-1", "Admin Demo", "ADMIN", "sandbox-hash", true)
    private val scheduler = RecordingScheduler()

    // Seeds users, opens a shift and confirms one cash and one card sale.
    private suspend fun DesktopUseCaseFixture.shiftWithTwoSales(repository: DesktopPosRepository): Triple<Shift, Sale, Sale> {
        seed()
        runner.write {
            userAndDeviceDao().upsertUsers(
                listOf(
                    LocalUserEntity("u-1", "Cajera Demo", "CASHIER", "sandbox-hash", true),
                    LocalUserEntity("m-1", "Gerente Demo", "MANAGER", "sandbox-hash", true),
                    LocalUserEntity(admin.id, admin.displayName, admin.role, admin.pinHash, true),
                ),
            )
        }
        val shift = repository.openShift("u-1", 50_000L)!!
        val cash = repository.confirmSale(shift, listOf(catalogLine(agua, 2)), PaymentMethod.CASH, 5_000L).getOrThrow()
        val card = repository.confirmSale(shift, listOf(catalogLine(sandwich, 1)), PaymentMethod.EXTERNAL_CARD_MP, 3_500L).getOrThrow()
        return Triple(shift, cash, card)
    }

    private fun DesktopUseCaseFixture.repository() = DesktopPosRepository(DesktopOperations(provider, settings, mode), settings)

    private fun holder(repository: DesktopPosRepository, scope: CoroutineScope) =
        ManagerHolder(admin, repository, FakeRemoteOperations(), scheduler, scope, Dispatchers.Unconfined)

    @Test
    fun historyAndDailySummaryReflectCashCancellation() = holderTest { scope ->
        DesktopUseCaseFixture(tempFolder.newFolder().toPath()).use { fixture ->
            val repository = fixture.repository()
            val (shift, cash, card) = fixture.shiftWithTwoSales(repository)
            val manager = holder(repository, scope)

            manager.loadSummary()
            manager.loadSales(shift.id)
            assertEquals(2, manager.state.value.summary?.ticketCount)
            assertEquals(setOf(cash.id, card.id), manager.state.value.sales.map { it.id }.toSet())

            assertTrue(manager.cancelCashSale(shift.id, cash, admin, "Cobro duplicado"))

            val state = manager.state.value
            // History keeps the ticket, now marked cancelled; the summary drops it from the totals.
            assertEquals("CANCELLED", state.sales.single { it.id == cash.id }.status)
            assertEquals("Venta ${cash.folio} cancelada y auditada.", state.historyMessage)
            assertEquals(1, state.summary?.ticketCount)
            assertEquals(1, state.summary?.cancelledCount)
            assertEquals(card.totalCentavos, state.summary?.netCentavos)
            assertEquals(0L, state.summary?.cashCollectedCentavos)
            assertEquals(1, scheduler.syncs)
        }
    }

    @Test
    fun cardSaleCannotBeCancelledAndKeepsSummary() = holderTest { scope ->
        DesktopUseCaseFixture(tempFolder.newFolder().toPath()).use { fixture ->
            val repository = fixture.repository()
            val (shift, _, card) = fixture.shiftWithTwoSales(repository)
            val manager = holder(repository, scope)

            assertEquals(false, manager.cancelCashSale(shift.id, card, admin, "No aplica"))

            assertEquals(2, repository.dailySummary().ticketCount)
            assertEquals(0, scheduler.syncs)
        }
    }

    @Test
    fun reprintQueuesDuplicateTicketAndWakesPrinter() = holderTest { scope ->
        DesktopUseCaseFixture(tempFolder.newFolder().toPath()).use { fixture ->
            val repository = fixture.repository()
            val (_, cash, _) = fixture.shiftWithTwoSales(repository)
            val manager = holder(repository, scope)

            manager.reprintSale(cash.id)
            withTimeout(10_000) { manager.state.first { it.historyMessage != null } }

            val duplicates = fixture.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").filter { it.duplicate }
            assertEquals(listOf(cash.id), duplicates.map { it.saleId })
            assertEquals(1, scheduler.prints)
            assertEquals("Reimpresión enviada a la impresora o a la cola local.", manager.state.value.historyMessage)
        }
    }

    @Test
    fun dailySummaryOnlyCountsTheRequestedDay() = holderTest { _ ->
        DesktopUseCaseFixture(tempFolder.newFolder().toPath()).use { fixture ->
            val repository = fixture.repository()
            fixture.shiftWithTwoSales(repository)
            val tomorrow = System.currentTimeMillis() + 24 * 60 * 60 * 1000L

            val summary = repository.dailySummary(tomorrow)

            assertEquals(0, summary.ticketCount)
            assertEquals(0L, summary.netCentavos)
            assertTrue(summary.topProducts.isEmpty())
        }
    }

    @Test
    fun withdrawalsLoadForTheShift() = holderTest { scope ->
        DesktopUseCaseFixture(tempFolder.newFolder().toPath()).use { fixture ->
            val repository = fixture.repository()
            val (shift, _, _) = fixture.shiftWithTwoSales(repository)
            repository.recordWithdrawal(shift, 1_000L, "m-1", "1234")!!
            val manager = holder(repository, scope)

            manager.loadWithdrawals(shift.id)

            val detail = manager.state.value.withdrawals.single()
            assertEquals(1_000L, detail.withdrawal.amountCentavos)
            assertEquals("Gerente Demo", detail.authorizer?.displayName)
        }
    }
}
