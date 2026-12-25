package io.github.alexistrejo.pimienta.pos.desktop.app

import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.presentation.DevicesOperations
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ManagerOperations
import io.github.alexistrejo.pimienta.pos.desktop.presentation.SaleOperations
import io.github.alexistrejo.pimienta.pos.desktop.presentation.SetupOperations
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ShiftCloseOperations
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ShiftOpeningOperations
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopCreateTrainingProduct
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopPosQueries
import io.github.alexistrejo.pimienta.pos.desktop.usecase.DesktopUpdateTrainingProduct
import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.InventoryMovementKind
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.PrintJobSummary
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleDiscountDraft
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import io.github.alexistrejo.pimienta.pos.domain.WithdrawalDetail
import java.util.UUID
import kotlinx.coroutines.flow.Flow

// Facade behind the screen-holder ports, ported from Mobile PosRepository. Every write is a Desktop use case
// bound to one mode's database and every read goes through DesktopPosQueries. Screens never see it directly.
class DesktopPosRepository(
    private val operations: DesktopOperations,
    private val localSettings: LocalSettings,
) : SaleOperations, ShiftOpeningOperations, ShiftCloseOperations, ManagerOperations, DevicesOperations, SetupOperations {
    private val mode: RuntimeMode = operations.mode
    val queries = DesktopPosQueries(operations.runner.database)
    private val createTrainingProductUseCase = DesktopCreateTrainingProduct(operations.runner, mode)
    private val updateTrainingProductUseCase = DesktopUpdateTrainingProduct(operations.runner, mode)

    override fun mode() = mode

    // Local display preferences (LocalSettings port).
    override fun kitchenTicketPrintFilterEnabled(): Boolean = localSettings.kitchenTicketPrintFilterEnabled()
    override fun setKitchenTicketPrintFilterEnabled(enabled: Boolean) {
        localSettings.setKitchenTicketPrintFilterEnabled(enabled)
    }
    override fun salesCardNamesUppercase(): Boolean = localSettings.salesCardNamesUppercase()
    override fun setSalesCardNamesUppercase(enabled: Boolean) {
        localSettings.setSalesCardNamesUppercase(enabled)
    }
    override fun salesCardShowSku(): Boolean = localSettings.salesCardShowSku()
    override fun setSalesCardShowSku(enabled: Boolean) {
        localSettings.setSalesCardShowSku(enabled)
    }
    // Admin Manager resumen privacy; Gerente ignores this and always sees masked amounts in UI.
    override fun managerMoneyHidden(): Boolean = localSettings.managerMoneyHidden()
    override fun setManagerMoneyHidden(hidden: Boolean) {
        localSettings.setManagerMoneyHidden(hidden)
    }

    // Reads.
    override suspend fun highSaleWarningCentavos(): Long? = queries.highSaleWarningCentavos()
    override suspend fun highChangeWarningCentavos(): Long? = queries.highChangeWarningCentavos()
    override suspend fun device(): DeviceInfo? = queries.device()
    override fun isTrainingMode(): Boolean = mode == RuntimeMode.SANDBOX
    override suspend fun renameLocalDevice(name: String): Boolean = operations.runner.write {
        val dao = userAndDeviceDao()
        val device = dao.currentDevice() ?: return@write false
        dao.upsertDevice(device.copy(name = name))
        true
    }
    override fun observeProducts(): Flow<List<Product>> = queries.observeProducts()
    override fun observePendingEvents(): Flow<Int> = queries.observePendingEvents()
    override suspend fun saleCategoryNames(): List<String> = queries.saleCategoryNames()
    override suspend fun findProductByCode(code: String): Product? = queries.findProductByCode(code)
    override suspend fun pendingEvents(): Int = queries.pendingEvents()
    override suspend fun withdrawalDetails(shiftId: String): List<WithdrawalDetail> = queries.withdrawalDetails(shiftId)
    override suspend fun shiftCloseBreakdown(shift: Shift): ShiftCloseBreakdown = queries.shiftCloseBreakdown(shift)
    override suspend fun salesForShift(shiftId: String): List<Sale> = queries.salesForShift(shiftId)
    override suspend fun pendingPrintJobs(): List<PrintJobSummary> = queries.pendingPrintJobs()
    override suspend fun cashCounts(shiftId: String): List<CashCountAttempt> = queries.cashCounts(shiftId)
    override suspend fun dailySummary(now: Long): DashboardSummary = queries.dailySummary(now)

    // Writes.
    override suspend fun authenticate(userId: String, pin: String): Boolean = operations.authenticate(userId, pin)

    override suspend fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product> = createTrainingProductUseCase(name, salePriceCentavos, saleCategory, barcode, controlledStock)

    override suspend fun updateTrainingProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> = updateTrainingProductUseCase(product, name, salePriceCentavos, controlledStock, barcode, saleCategory)

    override suspend fun openShift(userId: String, openingCashCentavos: Long): Shift? =
        operations.openShift(userId, openingCashCentavos)

    override suspend fun recordWithdrawal(shift: Shift, amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal? =
        operations.recordCashWithdrawal(shift, amountCentavos, authorizedById, pin)

    suspend fun recordInventoryMovement(shift: Shift, product: Product, quantity: Int, kind: InventoryMovementKind, reason: String): Boolean =
        operations.recordInventoryMovement(shift, product, quantity, kind, reason)

    override suspend fun submitCashCount(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt? =
        operations.submitCashCount(shift, totalCentavos, denominations)

    override suspend fun rejectCashCount(attemptId: String, note: String): Boolean = operations.rejectCashCount(attemptId, note)

    override suspend fun approveShiftClose(
        shift: Shift,
        attempt: CashCountAttempt,
        manager: LocalUser,
        pin: String,
        printTicket: Boolean,
    ): Result<Boolean> = operations.approveShiftClose(shift, attempt, manager, pin, printTicket)

    override suspend fun requestReprint(documentId: String, documentType: String) =
        operations.requestTicketReprint(documentId, documentType)

    override suspend fun reprintLatestTicket(): String? = operations.requestTicketReprint.latestTicket()

    override suspend fun cancelCashSale(sale: Sale, authorizer: LocalUser, reason: String): Boolean =
        operations.cancelCashSale(sale, authorizer, reason)

    // A fresh operation id per press keeps Mobile's one-sale-per-confirm behavior (Mobile has no operation id).
    override suspend fun confirmSale(
        shift: Shift,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft?,
    ): Result<Sale> = operations.confirmSale(UUID.randomUUID().toString(), shift.id, lines, method, tenderedCentavos, discount)
}
