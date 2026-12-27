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
import io.github.alexistrejo.pimienta.pos.presentation.DevicesOperations
import io.github.alexistrejo.pimienta.pos.presentation.ManagerOperations
import io.github.alexistrejo.pimienta.pos.presentation.SaleOperations
import io.github.alexistrejo.pimienta.pos.presentation.SetupOperations
import io.github.alexistrejo.pimienta.pos.presentation.ShiftCloseOperations
import io.github.alexistrejo.pimienta.pos.presentation.ShiftOpeningOperations
import kotlinx.coroutines.flow.Flow

// Temporary facade behind the screen-holder ports. It only exposes domain DTOs; every write is a
// use case in domain/usecase and every read goes through PosQueries. Screens never see it directly.
class PosRepository(
    private val provider: PosDatabaseProvider,
    private val mode: RuntimeMode = provider.modes.mode(),
    private val localSettings: LocalSettings,
) : SaleOperations, ShiftOpeningOperations, ShiftCloseOperations, ManagerOperations, DevicesOperations, SetupOperations {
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
    override fun highSaleWarningCentavos(): Long? = queries.highSaleWarningCentavos()
    override fun highChangeWarningCentavos(): Long? = queries.highChangeWarningCentavos()
    // Local enrolled device row (name, visibleCode, minAppVersion) for diagnostics UI.
    override fun device(): DeviceInfo? = queries.device()
    override fun isTrainingMode(): Boolean = mode == RuntimeMode.SANDBOX
    override fun renameLocalDevice(name: String): Boolean {
        val dao = provider.database(mode).operationsDao()
        val device = dao.device() ?: return false
        dao.insertDevice(device.copy(name = name))
        return true
    }
    fun syncState(): SyncStatus? = queries.syncState()
    fun users(): List<LocalUser> = queries.users()
    fun products(): List<Product> = queries.products()
    override fun observeProducts(): Flow<List<Product>> = queries.observeProducts()
    fun observeUsers(): Flow<List<LocalUser>> = queries.observeUsers()
    fun observePolicy(): Flow<PosPolicy?> = queries.observePolicy()
    fun observeSyncState(): Flow<SyncStatus?> = queries.observeSyncState()
    override fun observePendingEvents(): Flow<Int> = queries.observePendingEvents()
    override fun saleCategoryNames(): List<String> = queries.saleCategoryNames()
    override fun findProductByCode(code: String): Product? = queries.findProductByCode(code)
    fun activeShift(): Shift? = queries.activeShift()
    fun observeActiveShift(): Flow<Shift?> = queries.observeActiveShift()
    fun findShift(id: String): Shift? = queries.findShift(id)
    override fun pendingEvents(): Int = queries.pendingEvents()
    override fun withdrawalDetails(shiftId: String): List<WithdrawalDetail> = queries.withdrawalDetails(shiftId)
    override fun shiftCloseBreakdown(shift: Shift): ShiftCloseBreakdown = queries.shiftCloseBreakdown(shift)
    override fun salesForShift(shiftId: String): List<Sale> = queries.salesForShift(shiftId)
    override fun pendingPrintJobs(): List<PrintJobSummary> = queries.pendingPrintJobs()
    override fun cashCounts(shiftId: String): List<CashCountAttempt> = queries.cashCounts(shiftId)
    override fun dailySummary(now: Long): DashboardSummary = queries.dailySummary(now)

    // Writes (section 4.2 use cases).
    override fun authenticate(userId: String, pin: String): Boolean = authenticateUser(userId, pin)

    override fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product> = createTrainingProductUseCase(name, salePriceCentavos, saleCategory, barcode, controlledStock)

    override fun updateTrainingProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> = updateTrainingProductUseCase(product, name, salePriceCentavos, controlledStock, barcode, saleCategory)

    override fun openShift(userId: String, openingCashCentavos: Long): Shift? = openShiftUseCase(userId, openingCashCentavos)

    override fun recordWithdrawal(shift: Shift, amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal? =
        recordCashWithdrawal(shift, amountCentavos, authorizedById, pin)

    fun recordInventoryMovement(shift: Shift, product: Product, quantity: Int, kind: InventoryMovementKind, reason: String): Boolean =
        recordInventoryMovementUseCase(shift, product, quantity, kind, reason)

    override fun submitCashCount(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt? =
        submitCashCountUseCase(shift, totalCentavos, denominations)

    override fun rejectCashCount(attemptId: String, note: String): Boolean = rejectCashCountUseCase(attemptId, note)

    override fun approveShiftClose(
        shift: Shift,
        attempt: CashCountAttempt,
        manager: LocalUser,
        pin: String,
        printTicket: Boolean,
    ): Result<Boolean> = approveShiftCloseUseCase(shift, attempt, manager, pin, printTicket)

    override fun requestReprint(documentId: String, documentType: String) = requestTicketReprint(documentId, documentType)

    override fun reprintLatestTicket(): String? = requestTicketReprint.latestTicket()

    override fun cancelCashSale(sale: Sale, authorizer: LocalUser, reason: String): Boolean =
        cancelCashSaleUseCase(sale, authorizer, reason)

    override fun confirmSale(
        shift: Shift,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft?,
    ): Result<Sale> = confirmSaleUseCase(shift, lines, method, tenderedCentavos, discount)
}
