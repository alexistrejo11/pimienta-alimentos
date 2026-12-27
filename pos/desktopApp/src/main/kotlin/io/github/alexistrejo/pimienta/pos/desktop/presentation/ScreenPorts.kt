package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPortAccess
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterTarget
import io.github.alexistrejo.pimienta.pos.desktop.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.PrintJobSummary
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleDiscountDraft
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import io.github.alexistrejo.pimienta.pos.domain.WithdrawalDetail
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

// Same screen ports as Mobile's presentation/ScreenPorts.kt. Database reads and writes are suspend
// (Desktop DAOs are suspend); holders still call them inside withContext(io), so their code is unchanged.
// Local settings and mode() stay synchronous because holders read them while building their state.

// Checks a local PIN off the main thread; dialogs receive this instead of a repository.
fun interface PinCheck {
    suspend fun verify(userId: String, pin: String): Boolean
}

// Local PIN verification shared by every holder that signs an action.
interface PinOperations {
    suspend fun authenticate(userId: String, pin: String): Boolean
}

// Local reads and writes the sale screen needs.
interface SaleOperations : PinOperations {
    fun mode(): RuntimeMode
    fun salesCardNamesUppercase(): Boolean
    fun salesCardShowSku(): Boolean
    fun observePendingEvents(): Flow<Int>
    suspend fun pendingEvents(): Int
    suspend fun device(): DeviceInfo?
    suspend fun saleCategoryNames(): List<String>
    suspend fun findProductByCode(code: String): Product?
    suspend fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product>
    suspend fun confirmSale(
        shift: Shift,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft? = null,
    ): Result<Sale>
    suspend fun reprintLatestTicket(): String?
    suspend fun recordWithdrawal(shift: Shift, amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal?
}

// Authorizer PIN check and local shift opening for the Abrir turno screen.
interface ShiftOpeningOperations : PinOperations {
    suspend fun openShift(userId: String, openingCashCentavos: Long): Shift?
}

// Local reads and writes for the blind count and shift sealing.
interface ShiftCloseOperations : PinOperations {
    suspend fun shiftCloseBreakdown(shift: Shift): ShiftCloseBreakdown
    suspend fun cashCounts(shiftId: String): List<CashCountAttempt>
    suspend fun submitCashCount(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt?
    suspend fun rejectCashCount(attemptId: String, note: String): Boolean
    suspend fun approveShiftClose(
        shift: Shift,
        attempt: CashCountAttempt,
        manager: LocalUser,
        pin: String,
        printTicket: Boolean = true,
    ): Result<Boolean>
}

// Local reads and writes for the manager workspace (dashboard, history, withdrawals, products).
interface ManagerOperations : PinOperations {
    fun mode(): RuntimeMode
    fun managerMoneyHidden(): Boolean
    fun setManagerMoneyHidden(hidden: Boolean)
    suspend fun dailySummary(now: Long = System.currentTimeMillis()): DashboardSummary
    suspend fun salesForShift(shiftId: String): List<Sale>
    suspend fun requestReprint(documentId: String, documentType: String = "SALE")
    suspend fun cancelCashSale(sale: Sale, authorizer: LocalUser, reason: String): Boolean
    suspend fun withdrawalDetails(shiftId: String): List<WithdrawalDetail>
    fun observeProducts(): Flow<List<Product>>
    suspend fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product>
    suspend fun updateTrainingProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product>
}

// Local reads behind the devices and status panels.
interface DevicesOperations {
    fun mode(): RuntimeMode
    suspend fun device(): DeviceInfo?
    suspend fun pendingPrintJobs(): List<PrintJobSummary>
}

// Desktop-only printer choice: saved OS queue or port plus the candidates this PC offers.
// Replaces Mobile's Android USB/Bluetooth plumbing in the devices panel.
interface PrinterSetupOperations {
    fun target(): DesktopPrinterTarget?
    fun save(target: DesktopPrinterTarget)
    fun clear()
    suspend fun spoolerPrinters(): List<String>
    suspend fun ports(): List<String>
    suspend fun portAccess(name: String): DesktopPortAccess
}

// Register-local settings and cached site thresholds shown in Configuración.
interface SetupOperations {
    fun kitchenTicketPrintFilterEnabled(): Boolean
    fun setKitchenTicketPrintFilterEnabled(enabled: Boolean)
    fun salesCardNamesUppercase(): Boolean
    fun setSalesCardNamesUppercase(enabled: Boolean)
    fun salesCardShowSku(): Boolean
    fun setSalesCardShowSku(enabled: Boolean)
    suspend fun highSaleWarningCentavos(): Long?
    suspend fun highChangeWarningCentavos(): Long?
    suspend fun device(): DeviceInfo?
    fun isTrainingMode(): Boolean = false
    suspend fun renameLocalDevice(name: String): Boolean = false
}

// Server calls that only exist in production: foreground sync, catalog writes, and device rename.
internal interface RemoteOperations {
    suspend fun syncNow(): String
    suspend fun createProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        createdByOperatorId: Long?,
        controlledStock: Boolean,
    ): Result<Product>
    suspend fun updateProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product>
    fun pendingDeviceName(): String?
    suspend fun renameDevice(name: String): DeviceRenameResult
}

// Hardware check that prints a test ticket and returns the cashier-facing outcome.
fun interface DeviceDiagnostics {
    suspend fun printTestTicket(): String
}

// Everything the screen holders need, wired once per runtime mode by the window root.
internal class ScreenPorts(
    val mode: RuntimeMode,
    val sale: SaleOperations,
    val shiftOpening: ShiftOpeningOperations,
    val shiftClose: ShiftCloseOperations,
    val manager: ManagerOperations,
    val devices: DevicesOperations,
    val setup: SetupOperations,
    val remote: RemoteOperations,
    val scheduler: TaskScheduler,
    val diagnostics: DeviceDiagnostics,
    val printer: PrinterSetupOperations,
    val io: CoroutineDispatcher = Dispatchers.IO,
) {
    val training: Boolean get() = mode != RuntimeMode.PRODUCTION

    // Shared PIN check for authorization dialogs.
    val pinCheck = PinCheck { userId, pin -> withContext(io) { sale.authenticate(userId, pin) } }
}
