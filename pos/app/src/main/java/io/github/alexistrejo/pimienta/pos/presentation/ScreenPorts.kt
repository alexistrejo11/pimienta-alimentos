package io.github.alexistrejo.pimienta.pos.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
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

// Checks a local PIN off the main thread; dialogs receive this instead of a repository.
fun interface PinCheck {
    suspend fun verify(userId: String, pin: String): Boolean
}

// Local PIN verification shared by every holder that signs an action.
interface PinOperations {
    fun authenticate(userId: String, pin: String): Boolean
}

// Local reads and writes the sale screen needs (blocking; holders call them on the IO dispatcher).
interface SaleOperations : PinOperations {
    fun mode(): RuntimeMode
    fun salesCardNamesUppercase(): Boolean
    fun salesCardShowSku(): Boolean
    fun observePendingEvents(): Flow<Int>
    fun pendingEvents(): Int
    fun device(): DeviceInfo?
    fun saleCategoryNames(): List<String>
    fun findProductByCode(code: String): Product?
    fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product>
    fun confirmSale(
        shift: Shift,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft? = null,
    ): Result<Sale>
    fun reprintLatestTicket(): String?
    fun recordWithdrawal(shift: Shift, amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal?
}

// Authorizer PIN check and local shift opening for the Abrir turno screen.
interface ShiftOpeningOperations : PinOperations {
    fun openShift(userId: String, openingCashCentavos: Long): Shift?
}

// Local reads and writes for the blind count and shift sealing.
interface ShiftCloseOperations : PinOperations {
    fun shiftCloseBreakdown(shift: Shift): ShiftCloseBreakdown
    fun cashCounts(shiftId: String): List<CashCountAttempt>
    fun submitCashCount(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt?
    fun rejectCashCount(attemptId: String, note: String): Boolean
    fun approveShiftClose(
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
    fun dailySummary(now: Long = System.currentTimeMillis()): DashboardSummary
    fun salesForShift(shiftId: String): List<Sale>
    fun requestReprint(documentId: String, documentType: String = "SALE")
    fun cancelCashSale(sale: Sale, authorizer: LocalUser, reason: String): Boolean
    fun withdrawalDetails(shiftId: String): List<WithdrawalDetail>
    fun observeProducts(): Flow<List<Product>>
    fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product>
    fun updateTrainingProduct(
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
    fun device(): DeviceInfo?
    fun pendingPrintJobs(): List<PrintJobSummary>
}

// Tablet-local settings and cached site thresholds shown in Configuración.
interface SetupOperations {
    fun kitchenTicketPrintFilterEnabled(): Boolean
    fun setKitchenTicketPrintFilterEnabled(enabled: Boolean)
    fun salesCardNamesUppercase(): Boolean
    fun setSalesCardNamesUppercase(enabled: Boolean)
    fun salesCardShowSku(): Boolean
    fun setSalesCardShowSku(enabled: Boolean)
    fun highSaleWarningCentavos(): Long?
    fun highChangeWarningCentavos(): Long?
    fun device(): DeviceInfo?
    fun isTrainingMode(): Boolean = false
    fun renameLocalDevice(name: String): Boolean = false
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

// Everything the screen holders need, wired once per runtime mode by the activity.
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
    val io: CoroutineDispatcher = Dispatchers.IO,
) {
    val training: Boolean get() = mode != RuntimeMode.PRODUCTION

    // Shared PIN check for authorization dialogs.
    val pinCheck = PinCheck { userId, pin -> withContext(io) { sale.authenticate(userId, pin) } }
}
