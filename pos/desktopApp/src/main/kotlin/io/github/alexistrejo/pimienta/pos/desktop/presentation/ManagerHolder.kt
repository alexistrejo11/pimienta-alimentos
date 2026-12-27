package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.PosApiUserMessages
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.data.sync.planProductEdit
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.WithdrawalDetail
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Manager workspace data: daily summary, shift history, withdrawals, and catalog sync status (Mobile ManagerHolder).
data class ManagerUiState(
    val training: Boolean,
    val summary: DashboardSummary? = null,
    // Register-wide setting read by every role; only an Admin can change it. The Z close ignores it.
    val moneyHidden: Boolean = false,
    val sales: List<Sale> = emptyList(),
    val historyMessage: String? = null,
    val withdrawals: List<WithdrawalDetail> = emptyList(),
    val productSyncBusy: Boolean = false,
    val productSyncMessage: String? = null,
)

// Owns manager reads and actions (reprint, cancel, product writes); form fields stay in the dialogs.
internal class ManagerHolder(
    private val manager: LocalUser,
    private val ops: ManagerOperations,
    private val remote: RemoteOperations,
    private val scheduler: TaskScheduler,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutableState = MutableStateFlow(
        ManagerUiState(
            training = ops.mode() != RuntimeMode.PRODUCTION,
            moneyHidden = ops.managerMoneyHidden(),
        ),
    )
    val state: StateFlow<ManagerUiState> = mutableState.asStateFlow()

    // Live catalog so edits and creations show without reloading the screen.
    val products: Flow<List<Product>> = ops.observeProducts()

    suspend fun loadSummary() {
        val summary = withContext(io) { ops.dailySummary() }
        mutableState.update { it.copy(summary = summary) }
    }

    fun refreshSummary() {
        scope.launch { loadSummary() }
    }

    // Flips the register-wide money mask and persists it in local settings; Admin only.
    fun toggleMoneyPrivacy() {
        if (!manager.isAdmin) return
        val next = !state.value.moneyHidden
        mutableState.update { it.copy(moneyHidden = next) }
        ops.setManagerMoneyHidden(next)
    }

    suspend fun loadSales(shiftId: String) {
        val sales = withContext(io) { ops.salesForShift(shiftId) }
        mutableState.update { it.copy(sales = sales) }
    }

    suspend fun loadWithdrawals(shiftId: String) {
        val withdrawals = withContext(io) { ops.withdrawalDetails(shiftId) }
        mutableState.update { it.copy(withdrawals = withdrawals) }
    }

    // Queues a duplicate ticket and wakes the print queue.
    fun reprintSale(saleId: String) {
        scope.launch {
            withContext(io) { ops.requestReprint(saleId) }
            scheduler.enqueuePrint()
            mutableState.update { it.copy(historyMessage = "Reimpresión enviada a la impresora o a la cola local.") }
            loadSummary()
        }
    }

    // Cancels a cash sale with the admin already signed in; false keeps the dialog open.
    suspend fun cancelCashSale(shiftId: String, sale: Sale, authorizer: LocalUser, reason: String): Boolean {
        val ok = withContext(io) { ops.cancelCashSale(sale, authorizer, reason) }
        if (!ok) return false
        scheduler.enqueueSync()
        mutableState.update { it.copy(historyMessage = "Venta ${sale.folio} cancelada y auditada.") }
        loadSales(shiftId)
        loadSummary()
        return true
    }

    // Foreground push+pull from the products section.
    fun syncProducts() {
        val current = state.value
        if (current.productSyncBusy) return
        if (current.training) {
            mutableState.update { it.copy(productSyncMessage = "Capacitación: catálogo local.") }
            return
        }
        mutableState.update { it.copy(productSyncBusy = true, productSyncMessage = "Sincronizando con servidor…") }
        scope.launch {
            val message = withContext(io) { remote.syncNow() }
            mutableState.update { it.copy(productSyncBusy = false, productSyncMessage = syncSuccessMark(message)) }
        }
    }

    // Returns the error copy, or null when the product was saved.
    suspend fun createProduct(name: String, category: String, priceCentavos: Long, barcode: String?, controlled: Boolean): String? {
        val training = state.value.training
        val result = withContext(io) {
            if (training) {
                ops.createTrainingProduct(name, priceCentavos, category, barcode, controlled)
            } else {
                remote.createProduct(name, priceCentavos, category, barcode, null, controlled)
            }
        }
        return result.exceptionOrNull()?.let { error ->
            if (training) error.message ?: "No se pudo guardar el producto." else PosApiUserMessages.from(error)
        }
    }

    // Returns the error copy, or null when the product was saved or nothing changed.
    suspend fun updateProduct(
        product: Product,
        name: String,
        category: String,
        priceCentavos: Long,
        controlled: Boolean,
        barcode: String?,
    ): String? {
        val plan = planProductEdit(
            product.name,
            Money.fromCatalog(product.price),
            product.stockPolicy == "CONTROLLED",
            product.barcode,
            product.sku,
            name,
            priceCentavos,
            controlled,
            barcode,
            product.saleCategory,
            category,
        )
        if (!plan.rename && !plan.offer) return null
        val training = state.value.training
        val result = withContext(io) {
            if (training) {
                ops.updateTrainingProduct(product, name, priceCentavos, controlled, barcode, category)
            } else {
                remote.updateProduct(product, name, priceCentavos, controlled, barcode, category)
            }
        }
        return result.exceptionOrNull()?.let { it.message ?: "No se pudo guardar el producto." }
    }
}

// Highlights a successful foreground sync the way the status panels expect.
internal fun syncSuccessMark(message: String): String =
    if (message == "Sincronización completada.") "✓ Sincronización completada." else message
