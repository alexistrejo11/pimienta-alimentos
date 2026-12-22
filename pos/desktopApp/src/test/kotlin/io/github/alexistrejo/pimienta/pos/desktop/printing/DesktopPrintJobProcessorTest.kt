package io.github.alexistrejo.pimienta.pos.desktop.printing

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopApproveShiftClose
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopAuthenticateUser
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopConfirmSale
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopOpenShift
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopRecordCashWithdrawal
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopSubmitCashCount
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopUseCaseFixture
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.hardware.EscPosEncoder
import io.github.alexistrejo.pimienta.pos.hardware.PeripheralStatus
import io.github.alexistrejo.pimienta.pos.hardware.PrintFailure
import io.github.alexistrejo.pimienta.pos.hardware.PrintResult
import io.github.alexistrejo.pimienta.pos.hardware.PrintableLine
import io.github.alexistrejo.pimienta.pos.hardware.PrinterProfiles
import io.github.alexistrejo.pimienta.pos.hardware.TicketPrinter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset
import java.util.UUID

// Records printed bytes and returns scripted results (Mobile FakeTicketPrinter).
internal class RecordingTicketPrinter(var nextResult: PrintResult = PrintResult.Printed) : TicketPrinter {
    override val profile = PrinterProfiles.pos5890A
    override val status = MutableStateFlow(PeripheralStatus.READY)
    val printed = mutableListOf<ByteArray>()
    var throwOnPrint: Exception? = null

    override suspend fun print(bytes: ByteArray): PrintResult {
        throwOnPrint?.let { throw it }
        if (nextResult == PrintResult.Printed) printed += bytes.copyOf()
        return nextResult
    }
}

class DesktopPrintJobProcessorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pin1234Hash = "3383b6e47c9df8a2ff5f39fc976ddf7ae2591fa84434bb58594eef7a45981354"
    private val manager = LocalUser("m-1", "Gerente", "MANAGER", pin1234Hash, true)
    private val now = 1_700_000_000_000L
    private val tenMinutesAgo = now - 10 * 60 * 1000L
    private val fortyMinutesAgo = now - 40 * 60 * 1000L
    private val encoder = EscPosEncoder(PrinterProfiles.pos5890A)
    private val drawerKick = encoder.encodeCashDrawerKick()

    // ESC p 0 t1 t2 with the POS-5890A pulse; the standalone kick also carries init and feed bytes.
    private val drawerPulse = byteArrayOf(0x1B, 0x70, 0x00, 25, 250.toByte())

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    private suspend fun DesktopUseCaseFixture.seedUsers() = runner.write {
        userAndDeviceDao().upsertUsers(
            listOf(
                LocalUserEntity("m-1", "Gerente", "MANAGER", pin1234Hash, active = true),
                LocalUserEntity("u-1", "Cajero Demo", "CASHIER", pin1234Hash, active = true),
            ),
        )
    }

    private fun text(bytes: ByteArray) = String(bytes, Charset.forName(PrinterProfiles.pos5890A.codePage.charsetName))

    private fun ByteArray.contains(part: ByteArray): Boolean =
        (0..size - part.size).any { start -> part.indices.all { this[start + it] == part[it] } }

    private suspend fun DesktopUseCaseFixture.insertJob(job: PrintJobEntity) = runner.write { syncAndPrintDao().insertPrintJob(job) }

    private suspend fun DesktopUseCaseFixture.job(id: String) = db.syncAndPrintDao().findPrintJob(id)!!

    // Expiration rules: same cases as Mobile PrintJobExpirationTest.
    @Test
    fun expirationRulesMatchMobile() = runBlocking {
        fixture().use {
            it.seed()
            val confirm = DesktopConfirmSale(it.runner, it.settings)
            val open = DesktopOpenShift(it.runner)("u-1", 0L)!!
            val sale = confirm(UUID.randomUUID().toString(), open.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.CASH, 1_500L).getOrThrow()
            val dao = it.db.operationsDao()

            fun job(saleId: String, createdAt: Long, duplicate: Boolean = false, type: String = "SALE") =
                PrintJobEntity("j", saleId, "PENDING", duplicate, createdAt, type)

            assertFalse(DesktopPrintJobProcessor.shouldExpire(job(sale.id, tenMinutesAgo), dao, now))
            assertTrue(DesktopPrintJobProcessor.shouldExpire(job(sale.id, fortyMinutesAgo), dao, now))
            assertTrue(DesktopPrintJobProcessor.shouldExpire(job("x", fortyMinutesAgo, type = "SHIFT_CLOSE"), dao, now))
            assertFalse(DesktopPrintJobProcessor.shouldExpire(job(sale.id, fortyMinutesAgo, duplicate = true), dao, now))

            it.runner.write { operationsDao().updateShiftStatus(open.id, "CLOSED") }
            assertTrue(DesktopPrintJobProcessor.shouldExpire(job(sale.id, tenMinutesAgo), dao, now))
            assertTrue(DesktopPrintJobProcessor.shouldExpire(job(sale.id, tenMinutesAgo, type = "DRAWER_KICK"), dao, now))
            assertFalse(DesktopPrintJobProcessor.shouldExpire(job(sale.id, tenMinutesAgo, duplicate = true), dao, now))
        }
    }

    @Test
    fun cashSalePrintsTheMobileTicketWithDrawerPulseAndMarksPrinted() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 0L)!!
            val sale = DesktopConfirmSale(it.runner, it.settings)(
                UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 2), it.catalogLine(it.sandwich, 1)), PaymentMethod.CASH, 10_000L,
            ).getOrThrow()
            val job = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").single()
            val printer = RecordingTicketPrinter()
            val processor = DesktopPrintJobProcessor(it.db, printer)

            assertEquals(PrintDrain.DONE, processor.processNext(job.createdAtEpochMillis))
            assertEquals(PrintDrain.IDLE, processor.processNext(job.createdAtEpochMillis))

            val stored = it.db.operationsDao().findSaleById(sale.id)!!
            val expected = encoder.encode(
                saleTicket(
                    stored,
                    it.db.operationsDao().listSaleLines(stored.id).map { l -> PrintableLine(l.productName, l.quantity.toString(), l.subtotalCentavos) },
                    "Sede Demo",
                    "Calle 1",
                    duplicate = false,
                    isCash = true,
                ),
                openDrawer = true,
            )
            assertArrayEquals(expected, printer.printed.single())
            assertTrue(printer.printed.single().contains(drawerPulse))
            assertTrue(text(printer.printed.single()).contains("Efectivo"))
            val done = it.job(job.id)
            assertEquals("PRINTED", done.status)
            assertEquals(1, done.attemptCount)
            assertNull(done.lastError)
        }
    }

    @Test
    fun cardSaleDoesNotOpenTheDrawer() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 0L)!!
            DesktopConfirmSale(it.runner, it.settings)(
                UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.EXTERNAL_CARD_MP, 0L,
            ).getOrThrow()
            val job = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").single()
            val printer = RecordingTicketPrinter()

            DesktopPrintJobProcessor(it.db, printer).processNext(job.createdAtEpochMillis)

            assertFalse(printer.printed.single().contains(drawerPulse))
        }
    }

    @Test
    fun drawerKickOnlyOpensForCashSales() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 0L)!!
            val confirm = DesktopConfirmSale(it.runner, it.settings)
            val cash = confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.CASH, 1_500L).getOrThrow()
            val card = confirm(UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.EXTERNAL_CARD_MP, 0L).getOrThrow()
            it.runner.write {
                syncAndPrintDao().listPrintJobsByStatus("PENDING").forEach { j -> syncAndPrintDao().finishPrintJob(j.id, "PRINTED", null) }
            }
            it.insertJob(PrintJobEntity("kick-cash", cash.id, "PENDING", false, now, "DRAWER_KICK"))
            it.insertJob(PrintJobEntity("kick-card", card.id, "PENDING", false, now + 1, "DRAWER_KICK"))
            val printer = RecordingTicketPrinter()
            val processor = DesktopPrintJobProcessor(it.db, printer)

            processor.processNext(now + 1)
            processor.processNext(now + 1)

            assertArrayEquals(drawerKick, printer.printed.single())
            assertEquals("PRINTED", it.job("kick-cash").status)
            assertEquals("FAILED", it.job("kick-card").status)
            assertEquals("UNSUPPORTED", it.job("kick-card").lastError)
        }
    }

    @Test
    fun withdrawalAndShiftClosePrintOperationalDocuments() = runBlocking {
        fixture().use {
            it.seed()
            it.seedUsers()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val auth = DesktopAuthenticateUser(it.provider, RuntimeMode.SANDBOX)
            DesktopConfirmSale(it.runner, it.settings)(
                UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 2)), PaymentMethod.CASH, 5_000L,
            ).getOrThrow()
            DesktopRecordCashWithdrawal(it.runner, auth)(shift, 10_000L, "m-1", "1234")!!
            val attempt = DesktopSubmitCashCount(it.runner)(shift, 43_000L, "total=43000")!!
            DesktopApproveShiftClose(it.runner, auth)(shift, attempt, manager, "1234", printTicket = true).getOrThrow()
            val printer = RecordingTicketPrinter()
            val processor = DesktopPrintJobProcessor(it.db, printer)
            val queuedAt = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").maxOf { j -> j.createdAtEpochMillis }

            while (processor.processNext(queuedAt) != PrintDrain.IDLE) Unit

            val jobs = it.db.syncAndPrintDao().listPrintJobsByStatus("PRINTED").associateBy { j -> j.documentType }
            assertEquals(setOf("CASH_WITHDRAWAL", "SHIFT_CLOSE"), jobs.keys)
            // The sale job expires: Mobile expires automatic sale tickets once their shift is CLOSED.
            assertEquals("SALE", it.db.syncAndPrintDao().listPrintJobsByStatus("EXPIRED").single().documentType)
            val texts = printer.printed.map(::text)
            val withdrawal = texts.single { t -> t.contains("Retiro de efectivo") }
            assertTrue(withdrawal.contains("Cajero: Cajero Demo"))
            assertTrue(withdrawal.contains("Autorizo: Gerente"))
            val close = texts.single { t -> t.contains("Cierre de turno") }
            assertTrue(close.contains(shift.id.take(8).uppercase()))
            assertTrue(close.contains("--- PRODUCTOS VENDIDOS ---"))
            assertTrue(close.contains(it.agua.name))
            assertTrue(close.contains("Sangrias (1)"))
        }
    }

    @Test
    fun linkFailureRetriesLaterAndUnsupportedDocumentsDoNotBlockTheQueue() = runBlocking {
        fixture().use {
            it.seed()
            it.insertJob(PrintJobEntity("missing", "no-such-sale", "PENDING", false, now, "SALE"))
            it.insertJob(PrintJobEntity("kick", "no-such-sale", "PENDING", false, now + 1, "OTHER"))
            val printer = RecordingTicketPrinter()
            val processor = DesktopPrintJobProcessor(it.db, printer)

            // Missing documents fail UNSUPPORTED and are never picked again.
            assertEquals(PrintDrain.DONE, processor.processNext(now + 1))
            assertEquals(PrintDrain.DONE, processor.processNext(now + 1))
            assertEquals(PrintDrain.IDLE, processor.processNext(now + 1))
            assertEquals("UNSUPPORTED", it.job("missing").lastError)

            val shift = DesktopOpenShift(it.runner)("u-1", 0L)!!
            DesktopConfirmSale(it.runner, it.settings)(
                UUID.randomUUID().toString(), shift.id, listOf(it.catalogLine(it.agua, 1)), PaymentMethod.CASH, 1_500L,
            ).getOrThrow()
            val sale = it.db.syncAndPrintDao().listPrintJobsByStatus("PENDING").single()
            printer.nextResult = PrintResult.Failed(PrintFailure.DISCONNECTED)
            assertEquals(PrintDrain.RETRY_LATER, processor.processNext(sale.createdAtEpochMillis))
            assertEquals("DISCONNECTED", it.job(sale.id).lastError)

            printer.throwOnPrint = IllegalStateException("port vanished")
            assertEquals(PrintDrain.RETRY_LATER, processor.processNext(sale.createdAtEpochMillis))
            assertEquals("TRANSPORT_ERROR", it.job(sale.id).lastError)

            printer.throwOnPrint = null
            printer.nextResult = PrintResult.Printed
            assertEquals(PrintDrain.DONE, processor.processNext(sale.createdAtEpochMillis))
            assertEquals("PRINTED", it.job(sale.id).status)
            assertEquals(3, it.job(sale.id).attemptCount)
        }
    }

    @Test
    fun stalePrintingJobsAreReclaimedAndRecentOnesAreLeftAlone() = runBlocking {
        fixture().use {
            it.seed()
            it.insertJob(PrintJobEntity("old", "s", "PRINTING", true, now, "SALE", lastAttemptAtEpochMillis = now - 3 * 60_000L))
            it.insertJob(PrintJobEntity("recent", "s", "PRINTING", true, now, "SALE", lastAttemptAtEpochMillis = now - 30_000L))
            it.insertJob(PrintJobEntity("never", "s", "PRINTING", true, now, "SALE", lastAttemptAtEpochMillis = null))

            it.db.syncAndPrintDao().reclaimStalePrintingJobs(now - DesktopPrintJobProcessor.STALE_PRINTING_MAX_AGE_MILLIS, "STALE_PRINTING")

            assertEquals("FAILED", it.job("old").status)
            assertEquals("STALE_PRINTING", it.job("old").lastError)
            assertEquals("PRINTING", it.job("recent").status)
            assertEquals("FAILED", it.job("never").status)
        }
    }

    @Test
    fun claimIsLostWhenAnotherDrainAlreadyTookTheJob() = runBlocking {
        fixture().use {
            it.seed()
            it.insertJob(PrintJobEntity("j", "s", "PENDING", true, now, "SALE"))
            val queue = it.db.syncAndPrintDao()

            assertEquals(1, queue.markPrintJobPrinting("j", now))
            assertEquals(0, queue.markPrintJobPrinting("j", now))
        }
    }
}
