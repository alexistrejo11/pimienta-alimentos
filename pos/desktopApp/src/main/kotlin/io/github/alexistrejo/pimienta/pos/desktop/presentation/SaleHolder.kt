package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.PosApiUserMessages
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.DiscountMode
import io.github.alexistrejo.pimienta.pos.domain.DiscountQuote
import io.github.alexistrejo.pimienta.pos.domain.HighSaleWarning
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.PaymentMethod
import io.github.alexistrejo.pimienta.pos.domain.PosPolicy
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.SaleCalculator
import io.github.alexistrejo.pimienta.pos.domain.SaleDiscountDraft
import io.github.alexistrejo.pimienta.pos.domain.SaleLineType
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.UnusualChangeWarning
import io.github.alexistrejo.pimienta.pos.domain.formatOpenAmountProductName
import io.github.alexistrejo.pimienta.pos.domain.sortedCategoryNames
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Visible panel used by portrait tablets during a draft sale.
enum class PortraitPanel { CATALOG, CART }

// Sale screen state that is not pure layout. Search, category filter, and the splitter stay in Compose.
data class SaleUiState(
    val training: Boolean,
    val uppercaseNames: Boolean = false,
    val showSku: Boolean = false,
    val cart: List<CartLine> = emptyList(),
    val discount: SaleDiscountDraft? = null,
    val checkout: Boolean = false,
    val portraitPanel: PortraitPanel = PortraitPanel.CATALOG,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val tendered: String = "",
    val completedFolio: String? = null,
    val busy: Boolean = false,
    val reprintBusy: Boolean = false,
    val syncBusy: Boolean = false,
    val pendingEvents: Int = 0,
    val deviceVisibleCode: String? = null,
    val saleCategories: List<String> = emptyList(),
    // Net total shown in the high-sale modal, and the last total the cashier already accepted.
    val highSaleWarningNet: Long? = null,
    val acknowledgedHighSaleNet: Long? = null,
    // Cash tendered awaiting confirmation because the resulting change looks like a typo.
    val unusualChangeTendered: Long? = null,
    val pendingCatalogBarcode: String? = null,
    val createProductRequested: Boolean = false,
    val createProductLockedBarcode: String? = null,
    val createProductBusy: Boolean = false,
    val createProductError: String? = null,
    val openAmountRequested: Boolean = false,
    val selectedOpenCategory: String? = null,
) {
    // Quoted discount; null when there is no discount or the mode is blocked for this cart.
    val acceptedDiscount: DiscountQuote.Accepted?
        get() = discount?.let { SaleCalculator.quote(it.mode, cart, it.targetCentavos) as? DiscountQuote.Accepted }

    // Amount the customer pays. A blocked mode cannot be checked out.
    val chargeCentavos: Long
        get() = acceptedDiscount?.chargeCentavos ?: SaleCalculator.grossCentavos(cart)

    val courtesySale: Boolean
        get() = acceptedDiscount?.chargeCentavos == 0L
}

// Owns the cart, payment, scan, confirmation, and reprint flow; Compose only renders state and sends events.
internal class SaleHolder(
    private val shift: Shift,
    private val ops: SaleOperations,
    private val remote: RemoteOperations,
    private val scheduler: TaskScheduler,
    private val scope: CoroutineScope,
    private val users: () -> List<LocalUser>,
    private val policy: () -> PosPolicy?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    restored: String? = null,
) {
    private val mutableState = MutableStateFlow(initialState(restored))
    val state: StateFlow<SaleUiState> = mutableState.asStateFlow()

    // One-shot snackbar copy.
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    // Collects the pending-events badge and loads the device code until the caller cancels.
    suspend fun observe() = coroutineScope {
        launch {
            val code = withContext(io) { ops.device()?.visibleCode }
            mutableState.update { it.copy(deviceVisibleCode = code) }
        }
        ops.observePendingEvents().collect { count -> mutableState.update { it.copy(pendingEvents = count) } }
    }

    // Re-reads catalog display toggles; Configuración can change them while the manager panel is open.
    fun refreshDisplaySettings() {
        mutableState.update { it.copy(uppercaseNames = ops.salesCardNamesUppercase(), showSku = ops.salesCardShowSku()) }
    }

    // Categories offered when creating a product: server names first, catalog names as fallback.
    suspend fun loadCategories(products: List<Product>) {
        val names = withContext(io) {
            ops.saleCategoryNames().ifEmpty { sortedCategoryNames(products.map { it.saleCategory }) }
        }
        mutableState.update { it.copy(saleCategories = names) }
    }

    fun add(product: Product) {
        val current = state.value
        if (!product.available || current.busy) return
        val line = CartLine(
            productId = product.id,
            name = product.name,
            category = product.saleCategory,
            unitPriceCentavos = Money.fromCatalog(product.price),
            stockPolicy = product.stockPolicy,
            quantity = 1,
            lineType = SaleLineType.CATALOG,
            unitCostCentavos = Money.fromInput(product.cost),
        )
        val cart = if (current.cart.none { it.lineType == SaleLineType.CATALOG && it.productId == product.id }) {
            current.cart + line
        } else {
            current.cart.map {
                if (it.lineType == SaleLineType.CATALOG && it.productId == product.id) it.copy(quantity = it.quantity + 1) else it
            }
        }
        changeCart(cart, leaveCheckoutMessage = "Se agregó ${product.name}. Total actualizado.")
    }

    fun addPendingCatalogLine(barcode: String, centavos: Long) {
        val current = state.value
        if (current.busy || centavos <= 0) return
        val lineKey = "pending:$barcode:$centavos"
        val line = CartLine(
            productId = null,
            name = "Producto pendiente de catálogo · $barcode",
            category = "Pendiente de catálogo",
            unitPriceCentavos = centavos,
            stockPolicy = "UNLIMITED",
            quantity = 1,
            lineType = SaleLineType.PENDING_CATALOG,
            sourceBarcode = barcode,
        )
        val cart = if (current.cart.any { it.lineKey == lineKey }) {
            current.cart.map { if (it.lineKey == lineKey) it.copy(quantity = it.quantity + 1) else it }
        } else {
            current.cart + line
        }
        mutableState.update { it.copy(pendingCatalogBarcode = null) }
        changeCart(cart, leaveCheckoutMessage = "Se agregó producto pendiente. Total actualizado.")
    }

    // Adds one open-amount line. Quantity stays 1 so Corte Z can sum each capture.
    fun addOpenAmountLine(category: String, centavos: Long, concept: String = "") {
        val current = state.value
        if (current.busy || policy()?.allowOpenProducts != true || centavos <= 0) return
        val line = CartLine(
            productId = null,
            name = formatOpenAmountProductName(category, concept),
            category = category.trim(),
            unitPriceCentavos = centavos,
            stockPolicy = "NOT_CONTROLLED",
            quantity = 1,
            lineType = SaleLineType.OPEN_AMOUNT,
            sourceBarcode = null,
            cartLineId = java.util.UUID.randomUUID().toString(),
        )
        mutableState.update { it.copy(openAmountRequested = false, selectedOpenCategory = null) }
        changeCart(current.cart + line, leaveCheckoutMessage = "Se agregó producto abierto. Total actualizado.")
    }

    // Quantity edits and removals from the cart panel; any change drops the authorized discount.
    fun updateCart(cart: List<CartLine>) {
        mutableState.update { it.copy(cart = cart, discount = null).clearAcknowledgementIfEmpty() }
    }

    fun setDiscount(discount: SaleDiscountDraft?) = mutableState.update { it.copy(discount = discount) }
    fun setPaymentMethod(method: PaymentMethod) = mutableState.update { it.copy(paymentMethod = method) }
    fun setTendered(tendered: String) = mutableState.update { it.copy(tendered = tendered) }
    fun showPortraitPanel(panel: PortraitPanel) = mutableState.update { it.copy(portraitPanel = panel) }
    fun leaveCheckout() = mutableState.update { it.copy(checkout = false) }

    fun dismissCompleted(folio: String) = mutableState.update {
        if (it.completedFolio == folio) it.copy(completedFolio = null) else it
    }

    // First half of a scan: leaves checkout and returns the trimmed code, or null when the read is ignored.
    fun acceptScan(raw: String): String? {
        val current = state.value
        if (current.busy) return null
        if (current.checkout) {
            mutableState.update {
                it.copy(checkout = false, paymentMethod = PaymentMethod.CASH, tendered = "", portraitPanel = PortraitPanel.CART)
            }
        }
        return raw.trim().takeIf { it.isNotBlank() }
    }

    // Second half of a scan: resolves the code against the local catalog.
    suspend fun resolveScan(code: String) {
        val product = withContext(io) { ops.findProductByCode(code) }
        when {
            product == null -> mutableState.update { it.copy(pendingCatalogBarcode = code) }
            !product.available -> messageChannel.send("${product.name} no está disponible.")
            else -> add(product)
        }
    }

    fun dismissPendingCatalog() = mutableState.update { it.copy(pendingCatalogBarcode = null) }

    // Opens the create-product dialog; a scanned barcode stays locked in the form.
    fun requestCreateProduct(lockedBarcode: String? = null) = mutableState.update {
        if (lockedBarcode == null) {
            it.copy(createProductRequested = true, createProductLockedBarcode = null, createProductError = null)
        } else {
            it.copy(createProductRequested = true, createProductLockedBarcode = lockedBarcode)
        }
    }

    fun dismissCreateProduct() = mutableState.update {
        it.copy(createProductRequested = false, createProductLockedBarcode = null, createProductError = null)
    }

    // Training writes the local catalog; production creates the product on the server first.
    fun createProduct(name: String, category: String, priceCentavos: Long, barcode: String?, controlled: Boolean) {
        val current = state.value
        if (current.createProductBusy) return
        val training = current.training
        val operatorId = shift.cashierId.toLongOrNull()
        mutableState.update { it.copy(createProductBusy = true, createProductError = null) }
        scope.launch {
            val result = withContext(io) {
                if (training) {
                    ops.createTrainingProduct(name, priceCentavos, category, barcode, controlled)
                } else {
                    remote.createProduct(name, priceCentavos, category, barcode, operatorId, controlled)
                }
            }
            mutableState.update { it.copy(createProductBusy = false) }
            result.fold(
                onSuccess = { product ->
                    mutableState.update {
                        it.copy(createProductRequested = false, createProductLockedBarcode = null, pendingCatalogBarcode = null)
                    }
                    add(product)
                    messageChannel.send("${product.name} guardado en catálogo.")
                },
                onFailure = { error ->
                    val message = if (training) {
                        error.message ?: "No se pudo guardar el producto de práctica."
                    } else {
                        PosApiUserMessages.from(error)
                    }
                    mutableState.update { it.copy(createProductError = message) }
                },
            )
        }
    }

    fun openOpenAmount() = mutableState.update { it.copy(pendingCatalogBarcode = null, openAmountRequested = true) }
    fun openOpenAmountCategory(category: String) = mutableState.update { it.copy(selectedOpenCategory = category, openAmountRequested = true) }
    fun dismissOpenAmount() = mutableState.update { it.copy(openAmountRequested = false, selectedOpenCategory = null) }

    // Foreground push+pull so a product created on the web shows up without waiting for the worker.
    fun syncCatalogNow() {
        if (state.value.syncBusy) return
        val training = state.value.training
        scope.launch {
            mutableState.update { it.copy(syncBusy = true) }
            val message = if (training) {
                "Capacitación: no hay servidor. El producto queda en esta caja."
            } else {
                withContext(io) { remote.syncNow() }
            }
            mutableState.update { it.copy(syncBusy = false) }
            messageChannel.send(message)
        }
    }

    // Single entry to checkout for both layouts; asks once per total when it reaches the site threshold.
    fun requestCheckout() {
        val current = state.value
        if (current.discount != null && current.acceptedDiscount == null) return
        val net = current.chargeCentavos
        if (HighSaleWarning.shouldWarn(net, HighSaleWarning.thresholdCentavos(policy()), current.acknowledgedHighSaleNet)) {
            mutableState.update { it.copy(highSaleWarningNet = net) }
        } else {
            mutableState.update { it.copy(checkout = true) }
        }
    }

    fun reviewHighSale() = mutableState.update { it.copy(highSaleWarningNet = null) }

    fun acceptHighSale() = mutableState.update {
        val net = it.highSaleWarningNet ?: return@update it
        it.copy(acknowledgedHighSaleNet = net, highSaleWarningNet = null, checkout = true)
    }

    // Single confirm entry for both checkout layouts; asks before saving a cash sale with unusually high change.
    fun requestConfirm(method: PaymentMethod, tendered: Long) {
        val current = state.value
        if (current.busy) return
        if (UnusualChangeWarning.shouldWarn(method, tendered, current.chargeCentavos, UnusualChangeWarning.thresholdCentavos(policy()))) {
            mutableState.update { it.copy(unusualChangeTendered = tendered) }
        } else {
            confirm(method, tendered)
        }
    }

    fun reviewUnusualChange() = mutableState.update { it.copy(unusualChangeTendered = null) }

    fun acceptUnusualChange() {
        val tendered = state.value.unusualChangeTendered ?: return
        mutableState.update { it.copy(unusualChangeTendered = null) }
        confirm(PaymentMethod.CASH, tendered)
    }

    // Saves the sale through the use case, then asks the scheduler to print and sync.
    private fun confirm(method: PaymentMethod, tendered: Long) {
        val current = state.value
        if (current.busy) return
        mutableState.update { it.copy(busy = true) }
        scope.launch {
            val result = withContext(io) { ops.confirmSale(shift, current.cart, method, tendered, current.discount) }
            mutableState.update { it.copy(busy = false) }
            result.fold(
                onSuccess = { sale ->
                    mutableState.update {
                        it.copy(
                            cart = emptyList(),
                            checkout = false,
                            portraitPanel = PortraitPanel.CATALOG,
                            paymentMethod = PaymentMethod.CASH,
                            tendered = "",
                            discount = null,
                            acknowledgedHighSaleNet = null,
                            completedFolio = sale.folio,
                        )
                    }
                    val pending = withContext(io) { ops.pendingEvents() }
                    mutableState.update { it.copy(pendingEvents = pending) }
                    scheduler.enqueuePrint()
                    scheduler.enqueueSync()
                },
                onFailure = { error ->
                    messageChannel.send(error.message ?: "No se pudo confirmar la venta. El carrito se conservó.")
                },
            )
        }
    }

    // Reprints the newest ticket of the open shift without opening manager history.
    fun reprintLastTicket() {
        if (state.value.reprintBusy) return
        mutableState.update { it.copy(reprintBusy = true) }
        scope.launch {
            val folio = withContext(io) { ops.reprintLatestTicket() }
            if (folio == null) {
                messageChannel.send("No hay un ticket en este turno.")
            } else {
                scheduler.enqueuePrint()
                messageChannel.send("Último ticket $folio enviado a la impresora.")
            }
            mutableState.update { it.copy(reprintBusy = false) }
        }
    }

    // Records a safeguard withdrawal; null means the PIN or amount was rejected.
    suspend fun recordWithdrawal(amountCentavos: Long, authorizedById: String, pin: String): CashWithdrawal? {
        val withdrawal = withContext(io) { ops.recordWithdrawal(shift, amountCentavos, authorizedById, pin) } ?: return null
        scheduler.enqueuePrint()
        scheduler.enqueueSync()
        messageChannel.send("Sangría ${withdrawal.folio} registrada; comprobante en cola.")
        return withdrawal
    }

    // Serialized draft that survives rotation and process death (cart, discount, open dialogs).
    fun snapshot(): String {
        val current = state.value
        return Json.encodeToString(
            SaleSnapshot.serializer(),
            SaleSnapshot(
                cart = current.cart,
                discountAmountCentavos = current.discount?.amountCentavos,
                discountMode = current.discount?.mode?.name,
                discountTargetCentavos = current.discount?.targetCentavos,
                discountReason = current.discount?.reason.orEmpty(),
                discountAuthorizedById = current.discount?.authorizedBy?.id,
                checkout = current.checkout,
                portraitPanel = current.portraitPanel.name,
                paymentMethod = current.paymentMethod.name,
                tendered = current.tendered,
                completedFolio = current.completedFolio,
                highSaleWarningNet = current.highSaleWarningNet,
                acknowledgedHighSaleNet = current.acknowledgedHighSaleNet,
                unusualChangeTendered = current.unusualChangeTendered,
                pendingCatalogBarcode = current.pendingCatalogBarcode,
                createProductRequested = current.createProductRequested,
                createProductLockedBarcode = current.createProductLockedBarcode,
                openAmountRequested = current.openAmountRequested,
                selectedOpenCategory = current.selectedOpenCategory,
            ),
        )
    }

    // Replaces the cart; when the cashier was in checkout, returns to the cart and announces the new total.
    private fun changeCart(cart: List<CartLine>, leaveCheckoutMessage: String) {
        val wasCheckout = state.value.checkout
        mutableState.update {
            val next = it.copy(cart = cart, discount = null).clearAcknowledgementIfEmpty()
            if (wasCheckout) next.copy(checkout = false, portraitPanel = PortraitPanel.CART) else next
        }
        if (wasCheckout) messageChannel.trySend(leaveCheckoutMessage)
    }

    private fun SaleUiState.clearAcknowledgementIfEmpty(): SaleUiState =
        if (cart.isEmpty()) copy(acknowledgedHighSaleNet = null) else this

    private fun initialState(restored: String?): SaleUiState {
        val base = SaleUiState(
            training = ops.mode() != RuntimeMode.PRODUCTION,
            uppercaseNames = ops.salesCardNamesUppercase(),
            showSku = ops.salesCardShowSku(),
        )
        val saved = restored?.let { runCatching { Json.decodeFromString(SaleSnapshot.serializer(), it) }.getOrNull() } ?: return base
        return base.copy(
            cart = saved.cart,
            discount = saved.discount(users()),
            checkout = saved.checkout,
            portraitPanel = runCatching { PortraitPanel.valueOf(saved.portraitPanel) }.getOrDefault(PortraitPanel.CATALOG),
            paymentMethod = runCatching { PaymentMethod.valueOf(saved.paymentMethod) }.getOrDefault(PaymentMethod.CASH),
            tendered = saved.tendered,
            completedFolio = saved.completedFolio,
            highSaleWarningNet = saved.highSaleWarningNet,
            acknowledgedHighSaleNet = saved.acknowledgedHighSaleNet,
            unusualChangeTendered = saved.unusualChangeTendered,
            pendingCatalogBarcode = saved.pendingCatalogBarcode,
            createProductRequested = saved.createProductRequested,
            createProductLockedBarcode = saved.createProductLockedBarcode,
            openAmountRequested = saved.openAmountRequested,
            selectedOpenCategory = saved.selectedOpenCategory,
        )
    }
}

// Saveable form of the sale draft; the discount keeps only the authorizer id.
@Serializable
internal data class SaleSnapshot(
    val cart: List<CartLine> = emptyList(),
    val discountAmountCentavos: Long? = null,
    val discountMode: String? = null,
    val discountTargetCentavos: Long? = null,
    val discountReason: String = "",
    val discountAuthorizedById: String? = null,
    val checkout: Boolean = false,
    val portraitPanel: String = PortraitPanel.CATALOG.name,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val tendered: String = "",
    val completedFolio: String? = null,
    val highSaleWarningNet: Long? = null,
    val acknowledgedHighSaleNet: Long? = null,
    val unusualChangeTendered: Long? = null,
    val pendingCatalogBarcode: String? = null,
    val createProductRequested: Boolean = false,
    val createProductLockedBarcode: String? = null,
    val openAmountRequested: Boolean = false,
    val selectedOpenCategory: String? = null,
) {
    // Drops the discount when the authorizer is no longer on this tablet.
    fun discount(users: List<LocalUser>): SaleDiscountDraft? {
        val amount = discountAmountCentavos ?: return null
        val mode = discountMode?.let { runCatching { DiscountMode.valueOf(it) }.getOrNull() } ?: return null
        val authorizer = users.firstOrNull { it.id == discountAuthorizedById } ?: return null
        return SaleDiscountDraft(amount, discountReason, authorizer, mode, discountTargetCentavos)
    }
}

// Open-amount categories configured by the site policy.
internal fun policyOpenAmountCategories(policy: PosPolicy?): List<String> =
    policy?.let { runCatching { Json.decodeFromString<List<String>>(it.openAmountCategoriesJson) }.getOrDefault(emptyList()) }
        ?: emptyList()
