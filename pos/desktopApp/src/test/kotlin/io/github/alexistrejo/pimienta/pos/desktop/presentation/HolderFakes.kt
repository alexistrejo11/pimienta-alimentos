package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.desktop.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleCalculator
import io.github.alexistrejo.pimienta.pos.domain.SaleDiscountDraft
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

internal val testShift = Shift("shift-1", "device-1", "site-1", "42", 50_000L, 0L, "OPEN", 1L)
internal val testManager = LocalUser("user-mgr-1", "Gerente Carlos", "MANAGER", "hash", true)

internal fun testProduct(id: String, price: String = "25.00", available: Boolean = true) = Product(
    id = id,
    sku = "SKU-$id",
    barcode = "750$id",
    name = "Producto $id",
    saleCategory = "Bebidas",
    unit = "PZA",
    price = price,
    cost = "10.00",
    available = available,
    stock = "10",
    stockMin = "0",
    stockPolicy = "UNLIMITED",
    negativeStockLimit = null,
)

// Records scheduler requests instead of touching WorkManager.
internal class RecordingScheduler : TaskScheduler {
    var syncs = 0
    var prints = 0
    override fun enqueueSync() { syncs++ }
    override fun cancelSync() = Unit
    override fun enqueuePrint() { prints++ }
    override fun enqueuePrintAfterLink() = Unit
    override fun cancelPrint() = Unit
}

internal class FakeSaleOperations(var mode: RuntimeMode = RuntimeMode.SANDBOX) : SaleOperations {
    val catalog = mutableMapOf<String, Product>()
    val pending = MutableStateFlow(0)
    var confirmFailure: String? = null
    val confirmed = mutableListOf<List<CartLine>>()

    override suspend fun authenticate(userId: String, pin: String) = pin == "1234"
    override fun mode() = mode
    override fun salesCardNamesUppercase() = false
    override fun salesCardShowSku() = false
    override fun observePendingEvents(): Flow<Int> = pending
    override suspend fun pendingEvents() = pending.value
    override suspend fun device() = DeviceInfo("device-1", "Caja 1", "C1", 1L)
    override suspend fun saleCategoryNames() = emptyList<String>()
    override suspend fun findProductByCode(code: String) = catalog[code]
    override suspend fun createTrainingProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        controlledStock: Boolean,
    ): Result<Product> = Result.success(testProduct("new"))

    override suspend fun confirmSale(
        shift: Shift,
        lines: List<CartLine>,
        method: PaymentMethod,
        tenderedCentavos: Long,
        discount: SaleDiscountDraft?,
    ): Result<Sale> {
        confirmFailure?.let { return Result.failure(IllegalStateException(it)) }
        confirmed += lines
        pending.value += 1
        val total = SaleCalculator.grossCentavos(lines)
        return Result.success(
            Sale("sale-${confirmed.size}", "F-${confirmed.size}", shift.id, shift.cashierId, total, 0L, total, method.name, tenderedCentavos, tenderedCentavos - total, 0L),
        )
    }

    override suspend fun reprintLatestTicket(): String? = confirmed.size.takeIf { it > 0 }?.let { "F-$it" }
    override suspend fun recordWithdrawal(shift: Shift, amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal? = null
}

internal class FakeRemoteOperations : RemoteOperations {
    var syncs = 0
    override suspend fun syncNow(): String { syncs++; return "Sincronizado" }
    override suspend fun createProduct(
        name: String,
        salePriceCentavos: Long,
        saleCategory: String,
        barcode: String?,
        createdByOperatorId: Long?,
        controlledStock: Boolean,
    ): Result<Product> = Result.failure(UnsupportedOperationException())

    override suspend fun updateProduct(
        product: Product,
        name: String,
        salePriceCentavos: Long,
        controlledStock: Boolean,
        barcode: String?,
        saleCategory: String,
    ): Result<Product> = Result.failure(UnsupportedOperationException())

    override fun pendingDeviceName(): String? = null
    override suspend fun renameDevice(name: String): DeviceRenameResult = throw UnsupportedOperationException()
}

internal class FakeShiftCloseOperations : ShiftCloseOperations {
    val attempts = mutableListOf<CashCountAttempt>()
    val rejected = mutableListOf<Pair<String, String>>()
    var approved = 0
    var approveFailure: String? = null

    override suspend fun authenticate(userId: String, pin: String) = pin == "1234"
    override suspend fun shiftCloseBreakdown(shift: Shift) = ShiftCloseBreakdown(
        openingCashCentavos = shift.openingCashCentavos,
        cashSalesCentavos = 0L,
        cardSalesCentavos = 0L,
        courtesyGrossCentavos = 0L,
        discountsCentavos = 0L,
        grossCentavos = 0L,
        netCentavos = 0L,
        withdrawalsCentavos = 0L,
        withdrawalCount = 0,
        cancelledCount = 0,
        cancelledCashCentavos = 0L,
        ticketCount = 0,
        catalogCentavos = 0L,
        openAmountCentavos = 0L,
        openAmountQuantity = 0,
        pendingCatalogCentavos = 0L,
        pendingCatalogQuantity = 0,
    )

    override suspend fun cashCounts(shiftId: String) = attempts.filter { it.shiftId == shiftId }.reversed()

    override suspend fun submitCashCount(shift: Shift, totalCentavos: Long, denominations: String): CashCountAttempt {
        val attempt = CashCountAttempt("count-${attempts.size + 1}", shift.id, shift.cashierId, totalCentavos, denominations, "SUBMITTED", null, 0L)
        attempts += attempt
        return attempt
    }

    override suspend fun rejectCashCount(attemptId: String, note: String): Boolean {
        rejected += attemptId to note
        return true
    }

    override suspend fun approveShiftClose(
        shift: Shift,
        attempt: CashCountAttempt,
        manager: LocalUser,
        pin: String,
        printTicket: Boolean,
    ): Result<Boolean> {
        approveFailure?.let { return Result.failure(IllegalStateException(it)) }
        approved++
        return Result.success(true)
    }
}

// Runs a holder test on a supervised child scope so launched work can be drained with settle().
internal fun holderTest(block: suspend CoroutineScope.(CoroutineScope) -> Unit) = runBlocking {
    val scope = CoroutineScope(coroutineContext + SupervisorJob())
    try {
        block(scope)
    } finally {
        scope.cancel()
    }
}

internal suspend fun settle() = repeat(50) { yield() }
