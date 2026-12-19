package io.github.alexistrejo.pimienta.pos.domain

import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.data.local.PosDatabaseProvider
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.domain.usecase.ApproveShiftClose
import io.github.alexistrejo.pimienta.pos.domain.usecase.AuthenticateUser
import io.github.alexistrejo.pimienta.pos.domain.usecase.CancelCashSale
import io.github.alexistrejo.pimienta.pos.domain.usecase.ConfirmSale
import io.github.alexistrejo.pimienta.pos.domain.usecase.CreateTrainingProduct
import io.github.alexistrejo.pimienta.pos.domain.usecase.OpenShift
import io.github.alexistrejo.pimienta.pos.domain.usecase.PosLocalStore
import io.github.alexistrejo.pimienta.pos.domain.usecase.PosQueries
import io.github.alexistrejo.pimienta.pos.domain.usecase.RecordCashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.usecase.RecordInventoryMovement
import io.github.alexistrejo.pimienta.pos.domain.usecase.RejectCashCount
import io.github.alexistrejo.pimienta.pos.domain.usecase.RequestTicketReprint
import io.github.alexistrejo.pimienta.pos.domain.usecase.SubmitCashCount
import io.github.alexistrejo.pimienta.pos.domain.usecase.UpdateTrainingProduct
import kotlinx.coroutines.flow.Flow

// Temporary facade the screens still call. It only exposes domain DTOs; every write is a use case
// in domain/usecase and every read goes through PosQueries. Removed once UDF holders own the calls.
class PosRepository(
    provider: PosDatabaseProvider,
    private val mode: RuntimeMode = provider.modes.mode(),
    private val localSettings: LocalSettings,
) {
    private val store = PosLocalStore(provider, mode)
    private val queries = PosQueries(store)
    private val authenticateUser = AuthenticateUser(store)
    private val openShiftUseCase = OpenShift(store)
    private val confirmSaleUseCase = ConfirmSale(store, localSettings)
    private val cancelCashSaleUseCase = CancelCashSale(store)
    private val recordCashWithdrawal = RecordCashWithdrawal(store, authenticateUser)
    private val recordInventoryMovementUseCase = RecordInventoryMovement(store)
    private val submitCashCountUseCase = SubmitCashCount(store)
    private val rejectCashCountUseCase = RejectCashCount(store)
    private val approveShiftCloseUseCase = ApproveShiftClose(store, authenticateUser)
    private val requestTicketReprint = RequestTicketReprint(store)
    private val createTrainingProductUseCase = CreateTrainingProduct(store)
    private val updateTrainingProductUseCase = UpdateTrainingProduct(store)

    fun mode() = mode

    // Local display preferences (LocalSettings port).
    fun kitchenTicketPrintFilterEnabled(): Boolean = localSettings.kitchenTicketPrintFilterEnabled()
    fun setKitchenTicketPrintFilterEnabled(enabled: Boolean) {
        localSettings.setKitchenTicketPrintFilterEnabled(enabled)
    }
    fun salesCardNamesUppercase(): Boolean = localSettings.salesCardNamesUppercase()
    fun setSalesCardNamesUppercase(enabled: Boolean) {
        localSettings.setSalesCardNamesUppercase(enabled)
    }
    fun salesCardShowSku(): Boolean = localSettings.salesCardShowSku()
    fun setSalesCardShowSku(enabled: Boolean) {
        localSettings.setSalesCardShowSku(enabled)
    }
    // Admin Manager resumen privacy; Gerente ignores this and always sees masked amounts in UI.
    fun managerMoneyHidden(): Boolean = localSettings.managerMoneyHidden()
    fun setManagerMoneyHidden(hidden: Boolean) {
        localSettings.setManagerMoneyHidden(hidden)
    }

    // Reads.
    fun highSaleWarningCentavos(): Long? = queries.highSaleWarningCentavos()
    fun highChangeWarningCentavos(): Long? = queries.highChangeWarningCentavos()
    // Local enrolled device row (name, visibleCode, minAppVersion) for diagnostics UI.
    fun device(): DeviceInfo? = queries.device()
    fun syncState(): SyncStatus? = queries.syncState()
    fun users(): List<LocalUser> = queries.users()
    fun products(): List<Product> = queries.products()
    fun observeProducts(): Flow<List<Product>> = queries.observeProducts()
    fun observeUsers(): Flow<List<LocalUser>> = queries.observeUsers()
    fun observePolicy(): Flow<PosPolicy?> = queries.observePolicy()
    fun observeSyncState(): Flow<SyncStatus?> = queries.observeSyncState()
    fun observePendingEvents(): Flow<Int> = queries.observePendingEvents()
    fun saleCategoryNames(): List<String> = queries.saleCategoryNames()
    fun findProductByCode(code: String): Product? = queries.findProductByCode(code)
    fun activeShift(): Shift? = queries.activeShift()
    fun observeActiveShift(): Flow<Shift?> = queries.observeActiveShift()
    fun findShift(id: String): Shift? = queries.findShift(id)
    fun pendingEvents(): Int = queries.pendingEvents()
    fun withdrawalDetails(shiftId: String): List<WithdrawalDetail> = queries.withdrawalDetails(shiftId)
    fun shiftCloseBreakdown(shift: Shift): ShiftCloseBreakdown = queries.shiftCloseBreakdown(shift)
    fun salesForShift(shiftId: String): List<Sale> = queries.salesForShift(shiftId)
    fun pendingPrintJobs(): List<PrintJobSummary> = queries.pendingPrintJobs()
    fun cashCounts(shiftId: String): List<CashCountAttempt> = queries.cashCounts(shiftId)
    fun dailySummary(now: Long = System.currentTimeMillis()): DashboardSummary = queries.dailySummary(now)

    // Writes (section 4.2 use cases).
    fun authenticate(userId: String, pin: String): Boolean = authenticateUser(userId, pin)

    fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product> = createTrainingProductUseCase(name, salePriceCentavos, saleCategory, barcode, controlledStock)

    fun updateTrainingProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> = updateTrainingProductUseCase(product, name, salePriceCentavos, controlledStock, barcode, saleCategory)

    fun openShift(userId: String, openingCashCentavos: Long): Shift? = openShiftUseCase(userId, openingCashCentavos)

    fun recordWithdrawal(shift: Shift, amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal? =
        recordCashWithdrawal(shift, amountCentavos, authorizedById, pin)

    fun recordInventoryMovement(shift: Shift, product: Product, quantity: Int, kind: InventoryMovementKind, reason: String): Boolean =
        recordInventoryMovementUseCase(shift, product, quantity, kind, reason)

    fun submitCashCount(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt? =
        submitCashCountUseCase(shift, totalCentavos, denominations)

    fun rejectCashCount(attemptId: String, note: String): Boolean = rejectCashCountUseCase(attemptId, note)

    fun approveShiftClose(
        shift: Shift,
        attempt: CashCountAttempt,
        manager: LocalUser,
        pin: String,
        printTicket: Boolean = true,
    ): Result<Boolean> = approveShiftCloseUseCase(shift, attempt, manager, pin, printTicket)

    fun requestReprint(documentId: String, documentType: String = "SALE") = requestTicketReprint(documentId, documentType)

    fun reprintLatestTicket(): String? = requestTicketReprint.latestTicket()

    fun cancelCashSale(sale: Sale, authorizer: LocalUser, reason: String): Boolean =
        cancelCashSaleUseCase(sale, authorizer, reason)

    fun confirmSale(
        shift: Shift,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft? = null,
    ): Result<Sale> = confirmSaleUseCase(shift, lines, method, tenderedCentavos, discount)
}
