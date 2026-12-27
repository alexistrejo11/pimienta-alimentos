package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopOperations
import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopPosRepository
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopUseCaseFixture
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

// Full Corte Z through ShiftCloseHolder, the real repository and a file-backed Desktop database.
class ShiftCloseHolderDatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val manager = LocalUser("m-1", "Gerente Demo", "MANAGER", "sandbox-hash", true)
    private val scheduler = RecordingScheduler()

    @Test
    fun blindCountThenApprovalSealsShiftAndQueuesCloseTicket() = holderTest { scope ->
        DesktopUseCaseFixture(tempFolder.newFolder().toPath()).use { fixture ->
            fixture.seed()
            fixture.runner.write {
                userAndDeviceDao().upsertUsers(listOf(LocalUserEntity(manager.id, manager.displayName, manager.role, manager.pinHash, true)))
            }
            val repository = DesktopPosRepository(DesktopOperations(fixture.provider, fixture.settings, fixture.mode), fixture.settings)
            val shift = repository.openShift("u-1", 50_000L)!!
            repository.confirmSale(shift, listOf(fixture.catalogLine(fixture.agua, 2)), PaymentMethod.CASH, 3_000L).getOrThrow()
            val close = ShiftCloseHolder(shift, repository, scheduler, scope, Dispatchers.Unconfined)

            close.refresh()
            // Opening cash 500.00 plus one 30.00 cash sale.
            assertEquals(53_000L, close.state.value.breakdown?.expectedCashCentavos)

            close.setCount("520")
            close.submit()
            close.awaitState { it.stage == CountStage.VALIDATION && it.attempt != null }

            close.approve(manager, "1234")
            close.awaitState { it.stage == CountStage.COMPLETED }

            assertEquals(CountStage.COMPLETED, close.state.value.stage)
            assertNull(repository.queries.activeShift())
            val closeJobs = fixture.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").filter { it.documentType == "SHIFT_CLOSE" }
            assertEquals(1, closeJobs.size)
            assertEquals(1, scheduler.prints)
            assertEquals(2, scheduler.syncs)
        }
    }

    @Test
    fun wrongPinKeepsShiftOpen() = holderTest { scope ->
        DesktopUseCaseFixture(tempFolder.newFolder().toPath()).use { fixture ->
            fixture.seed()
            fixture.runner.write {
                userAndDeviceDao().upsertUsers(listOf(LocalUserEntity(manager.id, manager.displayName, manager.role, manager.pinHash, true)))
            }
            val repository = DesktopPosRepository(DesktopOperations(fixture.provider, fixture.settings, fixture.mode), fixture.settings)
            val shift = repository.openShift("u-1", 0L)!!
            val close = ShiftCloseHolder(shift, repository, scheduler, scope, Dispatchers.Unconfined)

            close.setCount("0")
            close.submit()
            close.awaitState { it.stage == CountStage.VALIDATION && it.attempt != null }
            // Training only accepts 1234 for non-Argon hashes.
            close.approve(manager, "0000")
            close.awaitState { !it.working && it.message != null }

            assertEquals(CountStage.VALIDATION, close.state.value.stage)
            assertEquals(false, close.state.value.message.isNullOrBlank())
            assertEquals(shift.id, repository.queries.activeShift()?.id)
            assertEquals(0, scheduler.prints)
        }
    }
}

// Room runs writes on its own threads, so tests wait for the holder state instead of yielding.
internal suspend fun ShiftCloseHolder.awaitState(predicate: (ShiftCloseUiState) -> Boolean) {
    withTimeout(10_000) { state.first(predicate) }
}
