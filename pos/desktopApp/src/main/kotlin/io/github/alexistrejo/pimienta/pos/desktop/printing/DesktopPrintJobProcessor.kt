package io.github.alexistrejo.pimienta.pos.desktop.printing

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.dao.OperationsDao
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.domain.WithdrawalLabels
import io.github.alexistrejo.pimienta.pos.hardware.EscPosEncoder
import io.github.alexistrejo.pimienta.pos.hardware.OperationalDocument
import io.github.alexistrejo.pimienta.pos.hardware.PrintFailure
import io.github.alexistrejo.pimienta.pos.hardware.PrintResult
import io.github.alexistrejo.pimienta.pos.hardware.PrintableLine
import io.github.alexistrejo.pimienta.pos.hardware.TicketDocument
import io.github.alexistrejo.pimienta.pos.hardware.TicketPrinter
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// One step of a print drain. RETRY_LATER stops the pass so a dead link is not opened again immediately.
enum class PrintDrain { IDLE, DONE, RETRY_LATER }

// Processes one durable print job without changing the sale or payment records.
// Port of Mobile PrintJobProcessor: same claim, expiration, documents and failure policy.
class DesktopPrintJobProcessor(
    private val database: DesktopPosDatabase,
    private val printer: TicketPrinter,
    private val encoder: EscPosEncoder = EscPosEncoder(printer.profile),
) {
    // Claims and processes the oldest retryable job. A link failure ends this drain; the scheduler retries later.
    suspend fun processNext(now: Long = System.currentTimeMillis()): PrintDrain {
        val queue = database.syncAndPrintDao()
        queue.reclaimStalePrintingJobs(now - STALE_PRINTING_MAX_AGE_MILLIS, "STALE_PRINTING")
        val job = queue.nextPrintJob() ?: return PrintDrain.IDLE

        // Automatic print jobs older than 30 minutes (or from closed shifts) expire to avoid wasting paper.
        if (shouldExpire(job, database.operationsDao(), now)) {
            queue.finishPrintJob(job.id, "EXPIRED", "EXPIRED_STALE_JOB")
            return PrintDrain.DONE
        }

        if (queue.markPrintJobPrinting(job.id, now) == 0) return PrintDrain.DONE
        val result = try {
            print(job)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            PrintResult.Failed(PrintFailure.TRANSPORT_ERROR)
        }
        return when (result) {
            PrintResult.Printed -> {
                queue.finishPrintJob(job.id, "PRINTED", null)
                PrintDrain.DONE
            }
            is PrintResult.Failed -> {
                queue.finishPrintJob(job.id, "FAILED", result.reason.name)
                // A bad document must not block later tickets. A dead link must not be retried in this same pass.
                if (result.reason == PrintFailure.UNSUPPORTED) PrintDrain.DONE else PrintDrain.RETRY_LATER
            }
        }
    }

    companion object {
        // Automatic print jobs older than 30 minutes expire to avoid paper waste when reconnecting.
        const val STALE_PRINT_JOB_MAX_AGE_MILLIS = 30 * 60 * 1000L

        // PRINTING jobs older than this are treated as crashed drains and returned to the retry queue.
        const val STALE_PRINTING_MAX_AGE_MILLIS = 2 * 60 * 1000L

        // Determines if an automatic ticket job is stale and should be expired without printing.
        internal suspend fun shouldExpire(
            job: PrintJobEntity,
            dao: OperationsDao,
            now: Long,
            maxAgeMillis: Long = STALE_PRINT_JOB_MAX_AGE_MILLIS,
        ): Boolean {
            // Manual reprints (duplicate = true) were explicitly requested and never auto-expire.
            if (job.duplicate) return false
            if (now - job.createdAtEpochMillis > maxAgeMillis) return true
            // Sale-linked jobs expire once the shift of the sale is CLOSED.
            if (job.documentType == "SALE" || job.documentType == "DRAWER_KICK") {
                val sale = dao.findSaleById(job.saleId)
                if (sale != null && dao.findShiftById(sale.shiftId)?.status == "CLOSED") return true
            }
            return false
        }
    }

    // Builds the current document snapshot and sends it through the configured printer.
    private suspend fun print(job: PrintJobEntity): PrintResult {
        val dao = database.operationsDao()
        val users = database.userAndDeviceDao()
        if (job.documentType == "DRAWER_KICK") {
            val sale = dao.findSaleById(job.saleId) ?: return PrintResult.Failed(PrintFailure.UNSUPPORTED)
            if (sale.paymentMethod != "CASH") return PrintResult.Failed(PrintFailure.UNSUPPORTED)
            return printer.print(encoder.encodeCashDrawerKick())
        }
        val openDrawer = when (job.documentType) {
            "SALE" -> dao.findSaleById(job.saleId)?.paymentMethod == "CASH"
            else -> false
        }
        val document = when (job.documentType) {
            "SALE" -> {
                val sale = dao.findSaleById(job.saleId) ?: return PrintResult.Failed(PrintFailure.UNSUPPORTED)
                val site = database.catalogDao().currentSite()
                saleTicket(
                    sale = sale,
                    lines = dao.listSaleLines(sale.id).map { PrintableLine(it.productName, it.quantity.toString(), it.subtotalCentavos) },
                    siteName = site?.name,
                    siteAddress = site?.address,
                    duplicate = job.duplicate,
                    isCash = sale.paymentMethod == "CASH",
                )
            }
            "CASH_WITHDRAWAL" -> {
                val withdrawal = dao.findCashWithdrawalById(job.saleId) ?: return PrintResult.Failed(PrintFailure.UNSUPPORTED)
                val cashier = WithdrawalLabels.operator(withdrawal.cashierId, users.findUserById(withdrawal.cashierId)?.displayName)
                val authorizer = WithdrawalLabels.operator(withdrawal.authorizedByUserId, users.findUserById(withdrawal.authorizedByUserId)?.displayName)
                val lines = listOf(
                    PrintableLine("Cajero: $cashier"),
                    PrintableLine("Autorizo: $authorizer (${WithdrawalLabels.role(withdrawal.authorizedByRole)})"),
                    PrintableLine("Motivo: ${WithdrawalLabels.reason(withdrawal.reason)}"),
                    PrintableLine("Importe retirado", "", withdrawal.amountCentavos),
                )
                OperationalDocument("Retiro de efectivo", withdrawal.folio, Instant.ofEpochMilli(withdrawal.createdAtEpochMillis), lines, withdrawal.amountCentavos)
            }
            "SHIFT_CLOSE" -> {
                val close = dao.findShiftCloseById(job.saleId) ?: return PrintResult.Failed(PrintFailure.UNSUPPORTED)
                val shift = dao.findShiftById(close.shiftId)
                val cashier = shift?.cashierId?.let { users.findUserById(it)?.displayName } ?: shift?.cashierId ?: "Cajero"
                val manager = users.findUserById(close.approvedByUserId)?.displayName ?: close.approvedByUserId
                val shiftId = close.shiftId
                val gross = dao.grossForShift(shiftId)
                val discounts = dao.discountsForShift(shiftId)
                val net = dao.netForShift(shiftId)
                val courtesy = dao.courtesyForShift(shiftId)
                val cash = dao.cashSalesForShift(shiftId)
                val card = dao.cardSalesForShift(shiftId)
                val ticketCount = dao.ticketCountForShift(shiftId)
                val cancelledCount = dao.cancelledCountForShift(shiftId)
                val cancelledCash = dao.cancelledCashForShift(shiftId)
                val withdrawals = dao.listCashWithdrawals(shiftId)
                val withdrawalTotal = dao.withdrawalsForShift(shiftId)
                val openAmount = dao.lineAmountForShift(shiftId, "OPEN_AMOUNT")
                val pendingCatalog = dao.lineAmountForShift(shiftId, "PENDING_CATALOG")
                val lines = dao.linesForShift(shiftId)

                val docLines = mutableListOf<PrintableLine>()
                docLines.add(PrintableLine("Cajero: $cashier"))
                docLines.add(PrintableLine("Autorizo: $manager"))
                if (shift != null) {
                    docLines.add(PrintableLine("Horario: ${formatTime(shift.openedAtEpochMillis)} - ${formatTime(close.approvedAtEpochMillis)}"))
                    docLines.add(PrintableLine("Fondo inicial", "1", shift.openingCashCentavos))
                }
                docLines.add(PrintableLine("Ventas brutas ($ticketCount tks)", "", gross))
                if (discounts > 0) docLines.add(PrintableLine("Descuentos", "", discounts))
                docLines.add(PrintableLine("Ventas netas", "", net))
                docLines.add(PrintableLine("Efectivo", "", cash))
                if (card > 0) docLines.add(PrintableLine("Tarjeta", "", card))
                if (courtesy > 0) docLines.add(PrintableLine("Cortesias", "", courtesy))
                if (openAmount > 0) docLines.add(PrintableLine("Monto abierto", "", openAmount))
                if (pendingCatalog > 0) docLines.add(PrintableLine("Sin catalogar", "", pendingCatalog))
                if (cancelledCount > 0) docLines.add(PrintableLine("Canceladas ($cancelledCount)", "", cancelledCash))
                if (withdrawals.isNotEmpty()) docLines.add(PrintableLine("Sangrias (${withdrawals.size})", "", withdrawalTotal))
                docLines.add(PrintableLine("Efectivo esperado", "1", close.expectedCashCentavos))
                docLines.add(PrintableLine("Efectivo contado", "1", close.countedCashCentavos))
                docLines.add(PrintableLine("Diferencia", "1", close.differenceCentavos))

                val productSummary = lines.groupBy { it.productName }.map { (name, items) ->
                    PrintableLine(name, "${items.sumOf { it.quantity }}", items.sumOf { it.subtotalCentavos })
                }.sortedByDescending { it.amountCentavos ?: 0L }
                if (productSummary.isNotEmpty()) {
                    docLines.add(PrintableLine("--- PRODUCTOS VENDIDOS ---"))
                    docLines.addAll(productSummary)
                }

                OperationalDocument(
                    title = "Cierre de turno",
                    folio = close.shiftId.take(8).uppercase(),
                    occurredAt = Instant.ofEpochMilli(close.approvedAtEpochMillis),
                    lines = docLines,
                    totalCentavos = close.countedCashCentavos,
                )
            }
            else -> return PrintResult.Failed(PrintFailure.UNSUPPORTED)
        }
        return printer.print(encoder.encode(document, openDrawer = openDrawer))
    }

    private fun formatTime(epochMillis: Long): String = try {
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))
    } catch (_: Exception) {
        ""
    }
}

// Sale ticket built at print time from the site row currently stored (Mobile saleTicket).
internal fun saleTicket(
    sale: SaleEntity,
    lines: List<PrintableLine>,
    siteName: String?,
    siteAddress: String?,
    duplicate: Boolean,
    isCash: Boolean,
): TicketDocument = TicketDocument(
    title = "Ticket de compra",
    folio = sale.folio,
    occurredAt = Instant.ofEpochMilli(sale.confirmedAtEpochMillis),
    lines = lines,
    totalCentavos = sale.totalCentavos,
    paymentLabel = spanishPaymentLabel(sale.paymentMethod),
    duplicate = duplicate,
    siteName = siteName,
    siteAddress = siteAddress,
    discountCentavos = sale.discountCentavos,
    tenderedCentavos = if (isCash) sale.tenderedCentavos else null,
    changeCentavos = if (isCash) sale.changeCentavos else null,
)

// Translates persisted payment codes into ticket-facing Spanish labels (copy of Mobile PeripheralStatusLabels.kt).
internal fun spanishPaymentLabel(method: String): String = when (method.uppercase()) {
    "CASH" -> "Efectivo"
    "CARD" -> "Tarjeta"
    "CORTESIA" -> "Cortesía"
    else -> method
}
