package io.github.alexistrejo.pimienta.pos.ui.sale
import io.github.alexistrejo.pimienta.pos.*
import io.github.alexistrejo.pimienta.pos.ui.catalog.*
import io.github.alexistrejo.pimienta.pos.ui.devices.*
import io.github.alexistrejo.pimienta.pos.ui.manager.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import io.github.alexistrejo.pimienta.pos.data.local.entity.*
import io.github.alexistrejo.pimienta.pos.app.PosApplication
import io.github.alexistrejo.pimienta.pos.data.printing.PrintWorker
import io.github.alexistrejo.pimienta.pos.data.sync.PosApiUserMessages
import io.github.alexistrejo.pimienta.pos.data.sync.ProvisioningRepository
import io.github.alexistrejo.pimienta.pos.data.sync.SyncWorker
import io.github.alexistrejo.pimienta.pos.data.sync.runForegroundSync
import io.github.alexistrejo.pimienta.pos.hardware.BarcodeScanner
import io.github.alexistrejo.pimienta.pos.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

// Serializes and restores the cart list across activity state saves.
private val CartListSaver: Saver<MutableState<List<CartLine>>, String> = Saver(
    save = { Json.encodeToString(it.value) },
    restore = {
        mutableStateOf(
            runCatching { Json.decodeFromString<List<CartLine>>(it) }
                .getOrDefault(emptyList())
        )
    }
)

// Renders a split workspace in landscape and readable alternate panels in portrait.
@Composable
internal fun Sale(
    repository: PosRepository,
    shift: ShiftEntity,
    cashier: String,
    users: List<LocalUserEntity>,
    products: List<ProductEntity>,
    policy: PosPolicyEntity? = null,
    syncState: SyncStateEntity? = null,
    dark: Boolean,
    onTheme: (Boolean) -> Unit,
    onShiftClosed: () -> Unit,
    scanner: BarcodeScanner? = null,
) {
    val scope = rememberCoroutineScope()
    var cart by rememberSaveable(saver = CartListSaver) { mutableStateOf<List<CartLine>>(emptyList()) }
    var category by rememberSaveable { mutableStateOf("Todos") }
    var search by rememberSaveable { mutableStateOf("") }
    var checkout by rememberSaveable { mutableStateOf(false) }
    var portraitPanel by rememberSaveable { mutableStateOf(PortraitPanel.CATALOG) }
    var catalogSplitWeight by rememberSaveable { mutableFloatStateOf(0.6f) }
    var completedFolio by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var reprintBusy by remember { mutableStateOf(false) }
    var paymentMethodDraft by rememberSaveable { mutableStateOf(PaymentMethod.CASH) }
    var tenderedDraft by rememberSaveable { mutableStateOf("") }
    var devicesOpen by rememberSaveable { mutableStateOf(false) }
    var managerAccessRequested by rememberSaveable { mutableStateOf(false) }
    var managerId by rememberSaveable { mutableStateOf<String?>(null) }
    val manager = remember(managerId, users) { users.firstOrNull { it.id == managerId } }
    // Re-read after leaving the manager panel, where Configuración can change it.
    val uppercaseNames = remember(managerId) { repository.salesCardNamesUppercase() }
    val showSku = remember(managerId) { repository.salesCardShowSku() }
    var discountAmountCentavos by rememberSaveable { mutableStateOf<Long?>(null) }
    var discountModeName by rememberSaveable { mutableStateOf<String?>(null) }
    var discountTargetCentavos by rememberSaveable { mutableStateOf<Long?>(null) }
    var discountReason by rememberSaveable { mutableStateOf("") }
    var discountAuthorizedById by rememberSaveable { mutableStateOf<String?>(null) }
    val discount = remember(discountAmountCentavos, discountModeName, discountTargetCentavos, discountReason, discountAuthorizedById, users) {
        val amount = discountAmountCentavos ?: return@remember null
        val mode = discountModeName?.let { runCatching { DiscountMode.valueOf(it) }.getOrNull() } ?: return@remember null
        val authorizer = users.firstOrNull { it.id == discountAuthorizedById } ?: return@remember null
        SaleDiscountDraft(amount, discountReason, authorizer, mode, discountTargetCentavos)
    }
    val acceptedDiscount = discount?.let { SaleCalculator.quote(it.mode, cart, it.targetCentavos) as? DiscountQuote.Accepted }
    // Charge is the quoted amount the customer pays. A blocked mode cannot be checked out.
    val chargeCentavos = acceptedDiscount?.chargeCentavos ?: cart.totalCentavos()
    val courtesySale = acceptedDiscount != null && acceptedDiscount.chargeCentavos == 0L
    fun updateDiscount(draft: SaleDiscountDraft?) {
        if (draft == null) {
            discountAmountCentavos = null
            discountModeName = null
            discountTargetCentavos = null
            discountReason = ""
            discountAuthorizedById = null
        } else {
            discountAmountCentavos = draft.amountCentavos
            discountModeName = draft.mode.name
            discountTargetCentavos = draft.targetCentavos
            discountReason = draft.reason
            discountAuthorizedById = draft.authorizedBy.id
        }
    }
    var discountRequested by rememberSaveable { mutableStateOf(false) }
    // Net total shown in the high-sale modal, and the last total the cashier already accepted.
    var highSaleWarningNet by rememberSaveable { mutableStateOf<Long?>(null) }
    var acknowledgedHighSaleNet by rememberSaveable { mutableStateOf<Long?>(null) }
    // Cash tendered awaiting confirmation because the resulting change looks like a typo.
    var unusualChangeTendered by rememberSaveable { mutableStateOf<Long?>(null) }
    var withdrawalRequested by rememberSaveable { mutableStateOf(false) }
    var pendingCatalogBarcode by rememberSaveable { mutableStateOf<String?>(null) }
    var createProductRequested by rememberSaveable { mutableStateOf(false) }
    var createProductLockedBarcode by rememberSaveable { mutableStateOf<String?>(null) }
    var createProductBusy by remember { mutableStateOf(false) }
    var createProductError by remember { mutableStateOf<String?>(null) }
    var syncBusy by remember { mutableStateOf(false) }
    var saleCategories by remember { mutableStateOf(emptyList<String>()) }
    var deviceVisibleCode by remember { mutableStateOf<String?>(null) }
    var openAmountRequested by rememberSaveable { mutableStateOf(false) }
    var selectedOpenCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var sectionsRequested by rememberSaveable { mutableStateOf(false) }
    var hideBarcodedProducts by rememberSaveable { mutableStateOf(false) }
    val feedbackHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    val mode = repository.mode()
    val (printerLabel, printerAlert) = rememberLivePrinterStatus(context, mode)
    val openAmountAllowed = policy?.allowOpenProducts ?: false
    val openAmountCategories = remember(policy) {
        policy?.let {
            runCatching {
                Json.decodeFromString<List<String>>(it.openAmountCategoriesJson)
            }.getOrDefault(emptyList())
        } ?: emptyList()
    }

    LaunchedEffect(repository) {
        repository.observePendingEvents().collect { pending = it }
    }
    LaunchedEffect(cart.isEmpty()) {
        if (cart.isEmpty()) acknowledgedHighSaleNet = null
    }
    LaunchedEffect(repository) {
        deviceVisibleCode = withContext(Dispatchers.IO) { repository.device()?.visibleCode }
    }
    LaunchedEffect(products) {
        saleCategories = withContext(Dispatchers.IO) {
            repository.saleCategoryNames().ifEmpty { sortedCategoryNames(products.map { it.saleCategory }) }
        }
    }

    // Drops products that have their own barcode so the grid keeps tap-only items.
    val visibleProductsForCategories = remember(products, hideBarcodedProducts, search) {
        if (!hideBarcodedProducts || search.isNotBlank()) products else products.filter { !it.hasDistinctBarcode() }
    }
    val categories = remember(products, visibleProductsForCategories, openAmountAllowed) {
        val base = listOf("Todos") + sortedCategoryNames(visibleProductsForCategories.map { it.saleCategory })
        if (openAmountAllowed) base + "Monto Abierto" else base
    }
    LaunchedEffect(categories) {
        if (category != "Todos" && category != "Monto Abierto" && category !in categories) {
            category = "Todos"
        }
    }
    val filtered = remember(products, category, search, hideBarcodedProducts) {
        products.filter { product ->
            val matchesFilter = !hideBarcodedProducts || search.isNotBlank() || !product.hasDistinctBarcode()
            val matchesCategory = category == "Todos" || category == "Monto Abierto" || product.saleCategory.equals(category, ignoreCase = true)
            val matchesSearch = search.isBlank() ||
                product.name.contains(search, ignoreCase = true) ||
                product.sku.contains(search, ignoreCase = true) ||
                product.barcode?.contains(search, ignoreCase = true) == true
            matchesFilter && matchesCategory && matchesSearch
        }
    }

    fun add(product: ProductEntity) {
        if (!product.available || busy) return
        val wasCheckout = checkout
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
        cart = if (cart.none { it.lineType == SaleLineType.CATALOG && it.productId == product.id }) {
            cart + line
        } else {
            cart.map {
                if (it.lineType == SaleLineType.CATALOG && it.productId == product.id) it.copy(quantity = it.quantity + 1) else it
            }
        }
        updateDiscount(null)
        if (wasCheckout) {
            checkout = false
            portraitPanel = PortraitPanel.CART
            scope.launch { feedbackHost.showSnackbar("Se agregó ${product.name}. Total actualizado.") }
        }
    }

    fun addPendingCatalogLine(barcode: String, centavos: Long) {
        if (busy || centavos <= 0) return
        val wasCheckout = checkout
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
        cart = if (cart.any { it.lineKey == lineKey }) {
            cart.map { if (it.lineKey == lineKey) it.copy(quantity = it.quantity + 1) else it }
        } else {
            cart + line
        }
        updateDiscount(null)
        pendingCatalogBarcode = null
        if (wasCheckout) {
            checkout = false
            portraitPanel = PortraitPanel.CART
            scope.launch { feedbackHost.showSnackbar("Se agregó producto pendiente. Total actualizado.") }
        }
    }

    fun submitCreatedProduct(name: String, category: String, priceCentavos: Long, barcode: String?, controlled: Boolean) {
        val operatorId = shift.cashierId.toLongOrNull()
        val app = context.applicationContext as PosApplication
        val training = repository.mode() != io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode.PRODUCTION
        if (createProductBusy) return
        createProductBusy = true
        scope.launch {
            createProductError = null
            val result = withContext(Dispatchers.IO) {
                if (training) {
                    repository.createTrainingProduct(name, priceCentavos, category, barcode, controlled)
                } else {
                    ProvisioningRepository(context, app.databaseProvider).createProduct(
                        name, priceCentavos, category, barcode, operatorId, controlled,
                    )
                }
            }
            createProductBusy = false
            result.fold(
                onSuccess = { product ->
                    createProductRequested = false
                    createProductLockedBarcode = null
                    pendingCatalogBarcode = null
                    add(product)
                    scope.launch { feedbackHost.showSnackbar("${product.name} guardado en catálogo.") }
                },
                onFailure = {
                    createProductError = if (training) {
                        it.message ?: "No se pudo guardar el producto de práctica."
                    } else {
                        PosApiUserMessages.from(it)
                    }
                },
            )
        }
    }

    fun syncCatalogNow() {
        if (syncBusy) return
        scope.launch {
            syncBusy = true
            val message = withContext(Dispatchers.IO) {
                if (repository.mode() != io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode.PRODUCTION) {
                    "Capacitación: no hay servidor. El producto queda en esta tablet."
                } else {
                    runForegroundSync(context)
                }
            }
            syncBusy = false
            feedbackHost.showSnackbar(message)
        }
    }

    // Adds one open-amount line. Quantity stays 1 so Corte Z can sum each capture.
    fun addOpenAmountLine(category: String, centavos: Long, concept: String = "") {
        if (busy || !openAmountAllowed || centavos <= 0) return
        val wasCheckout = checkout
        cart = cart + CartLine(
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
        openAmountRequested = false
        selectedOpenCategory = null
        updateDiscount(null)
        if (wasCheckout) {
            checkout = false
            portraitPanel = PortraitPanel.CART
            scope.launch { feedbackHost.showSnackbar("Se agregó producto abierto. Total actualizado.") }
        }
    }

    // Starts the scanner and routes reads through the same catalog resolver as search.
    LaunchedEffect(scanner) {
        scanner ?: return@LaunchedEffect
        scanner.start()
        scanner.events.collect { read ->
            if (busy) return@collect
            if (checkout) {
                checkout = false
                paymentMethodDraft = PaymentMethod.CASH
                tenderedDraft = ""
                portraitPanel = PortraitPanel.CART
            }
            val code = read.rawValue.trim()
            if (code.isBlank()) return@collect
            search = ""
            val product = withContext(Dispatchers.IO) { repository.findProductByCode(code) }
            when {
                product == null -> pendingCatalogBarcode = code
                !product.available -> scope.launch { feedbackHost.showSnackbar("${product.name} no está disponible.") }
                else -> add(product)
            }
        }
    }

    // Single entry to checkout for both layouts; asks once per total when it reaches the site threshold.
    fun requestCheckout() {
        if (discount != null && acceptedDiscount == null) return
        val net = chargeCentavos
        if (HighSaleWarning.shouldWarn(net, HighSaleWarning.thresholdCentavos(policy), acknowledgedHighSaleNet)) {
            highSaleWarningNet = net
        } else {
            checkout = true
        }
    }

    fun confirm(method: PaymentMethod, tendered: Long) {
        if (busy) return
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { repository.confirmSale(shift, cart, method, tendered, discount) }
            busy = false
            result.fold(
                onSuccess = { sale ->
                    cart = emptyList()
                    checkout = false
                    portraitPanel = PortraitPanel.CATALOG
                    paymentMethodDraft = PaymentMethod.CASH
                    tenderedDraft = ""
                    updateDiscount(null)
                    acknowledgedHighSaleNet = null
                    completedFolio = sale.folio
                    pending = withContext(Dispatchers.IO) { repository.pendingEvents() }
                    PrintWorker.enqueue(context)
                    SyncWorker.enqueue(context)
                },
                onFailure = { error ->
                    feedbackHost.showSnackbar(error.message ?: "No se pudo confirmar la venta. El carrito se conservó.")
                },
            )
        }
    }

    // Single confirm entry for both checkout layouts; asks before saving a cash sale with unusually high change.
    fun requestConfirm(method: PaymentMethod, tendered: Long) {
        if (busy) return
        val net = chargeCentavos
        if (UnusualChangeWarning.shouldWarn(method, tendered, net, UnusualChangeWarning.thresholdCentavos(policy))) {
            unusualChangeTendered = tendered
        } else {
            confirm(method, tendered)
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val landscape = maxWidth > maxHeight
        if (manager != null) {
            ManagerPanel(
                shift = shift,
                manager = manager,
                users = users,
                products = products,
                pendingEvents = pending,
                repository = repository,
                dark = dark,
                onTheme = onTheme,
                onReturnToSale = { managerId = null },
                onShiftClosed = {
                    managerId = null
                    onShiftClosed()
                },
            )
        } else if (devicesOpen) {
            DevicesScreen(
                repository = repository,
                onReturn = { devicesOpen = false },
                returnLabel = "Volver a caja",
            )
        } else Column(Modifier.fillMaxSize()) {
            StatusBar(
                cashier = cashier,
                pending = pending,
                syncLabel = if (policy?.stockless == true) salesOnlySyncLabel(pending) else inventorySyncLabel(syncState, pending),
                landscape = landscape,
                openManager = { managerAccessRequested = true },
                openDevices = { devicesOpen = true },
                openWithdrawal = { withdrawalRequested = true },
                withdrawalEnabled = !checkout && !busy,
                printerLabel = printerLabel,
                printerAlert = printerAlert,
                scannerLabel = "Lector HID",
                deviceVisibleCode = deviceVisibleCode,
                onCreateProduct = {
                    createProductLockedBarcode = null
                    createProductError = null
                    createProductRequested = true
                },
                onSyncNow = ::syncCatalogNow,
                syncBusy = syncBusy,
                createProductEnabled = !createProductBusy,
                reprintBusy = reprintBusy,
                // Reprints the newest ticket of the open shift without opening manager history.
                onReprintLastTicket = {
                    if (reprintBusy) return@StatusBar
                    reprintBusy = true
                    scope.launch {
                        val folio = withContext(Dispatchers.IO) { repository.reprintLatestTicket() }
                        if (folio == null) {
                            feedbackHost.showSnackbar("No hay un ticket en este turno.")
                        } else {
                            PrintWorker.enqueue(context)
                            feedbackHost.showSnackbar("Último ticket $folio enviado a la impresora.")
                        }
                        reprintBusy = false
                    }
                },
                onDiscount = { discountRequested = true },
                discountEnabled = cart.isNotEmpty() && !checkout && !busy,
                discountLabel = if (discount == null) "Descuento / cortesía" else "Editar descuento",
                onClearDiscount = if (discount != null && !checkout && !busy) ({ updateDiscount(null) }) else null,
            )
            SaleCompleted(completedFolio) { folio ->
                if (completedFolio == folio) completedFolio = null
            }
            if (discountRequested) {
                DiscountAuthorization(
                    users = users,
                    lines = cart,
                    current = discount,
                    repository = repository,
                    onDismiss = { discountRequested = false },
                    onAuthorized = { updateDiscount(it); discountRequested = false },
                )
            }
            if (withdrawalRequested) {
                CashWithdrawalAuthorization(
                    users = users,
                    repository = repository,
                    shift = shift,
                    onDismiss = { withdrawalRequested = false },
                    onRecorded = { withdrawalRequested = false; scope.launch { feedbackHost.showSnackbar("Sangría ${it.folio} registrada; comprobante en cola.") } },
                )
            }
            pendingCatalogBarcode?.let { barcode ->
                PendingCatalogDialog(
                    barcode = barcode,
                    openAmountAvailable = openAmountAllowed,
                    onDismiss = { pendingCatalogBarcode = null },
                    onConfirm = { addPendingCatalogLine(barcode, it) },
                    onSaveToCatalog = {
                        createProductLockedBarcode = barcode
                        createProductRequested = true
                    },
                    onOpenAmount = { pendingCatalogBarcode = null; openAmountRequested = true },
                )
            }
            if (createProductRequested) {
                CreatePosProductDialog(
                    categories = saleCategories,
                    lockedBarcode = createProductLockedBarcode,
                    sandbox = repository.mode() != io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode.PRODUCTION,
                    busy = createProductBusy,
                    error = createProductError,
                    onDismiss = {
                        createProductRequested = false
                        createProductLockedBarcode = null
                        createProductError = null
                    },
                    onSubmit = ::submitCreatedProduct,
                )
            }
            if (openAmountRequested) {
                OpenAmountDialog(
                    categories = openAmountCategories,
                    onDismiss = { 
                        openAmountRequested = false
                        selectedOpenCategory = null
                    },
                    onConfirm = { category, centavos, concept ->
                        addOpenAmountLine(category, centavos, concept)
                    },
                    initialCategory = selectedOpenCategory
                )
            }

            highSaleWarningNet?.let { net ->
                AmountWarningDialog(
                    title = "Total inusualmente alto",
                    amountCentavos = net,
                    reviewLabel = "Revisar venta",
                    onReview = { highSaleWarningNet = null },
                    onContinue = {
                        acknowledgedHighSaleNet = net
                        highSaleWarningNet = null
                        checkout = true
                    },
                )
            }

            unusualChangeTendered?.let { tendered ->
                val net = chargeCentavos
                AmountWarningDialog(
                    title = "Cambio inusualmente alto",
                    amountCentavos = SaleCalculator.changeCentavos(tendered, net),
                    reviewLabel = "Corregir",
                    onReview = { unusualChangeTendered = null },
                    onContinue = {
                        unusualChangeTendered = null
                        confirm(PaymentMethod.CASH, tendered)
                    },
                )
            }

            if (sectionsRequested) {
                SectionsDialog(
                    categories = categories,
                    selected = category,
                    onDismiss = { sectionsRequested = false },
                    onSelect = { category = it }
                )
            }

            if (landscape) {
                val isCatalogVisible = catalogSplitWeight > 0.05f
                val cartWeight = (1f - catalogSplitWeight).coerceAtLeast(0.2f)

                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val totalWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)

                    Row(Modifier.fillMaxSize()) {
                        if (isCatalogVisible) {
                            CatalogPanel(
                                modifier = Modifier.weight(catalogSplitWeight).fillMaxHeight(),
                                categories = categories,
                                selectedCategory = category,
                                onCategory = { category = it },
                                search = search,
                                onSearch = { search = it },
                                products = filtered,
                                onProduct = ::add,
                                openAmountEnabled = openAmountAllowed,
                                onOpenAmount = { pendingCatalogBarcode = null; openAmountRequested = true },
                                openAmountCategories = openAmountCategories,
                                onOpenAmountCategory = { cat ->
                                    selectedOpenCategory = cat
                                    openAmountRequested = true
                                },
                                onOpenSections = { sectionsRequested = true },
                                hideBarcoded = hideBarcodedProducts,
                                onToggleHideBarcoded = { hideBarcodedProducts = !hideBarcodedProducts },
                                uppercaseNames = uppercaseNames,
                                showSku = showSku,
                            )

                            CatalogSplitDivider(
                                onDragDelta = { deltaX ->
                                    val newWeight = (catalogSplitWeight + deltaX / totalWidthPx).coerceIn(0f, 0.8f)
                                    catalogSplitWeight = if (newWeight < 0.15f) 0f else newWeight
                                },
                                onCollapse = { catalogSplitWeight = 0f },
                            )
                        }

                        Box(Modifier.weight(if (isCatalogVisible) cartWeight else 1f).fillMaxHeight()) {
                            if (checkout) {
                                Checkout(
                                    modifier = Modifier.fillMaxSize().padding(12.dp),
                                    total = chargeCentavos,
                                    courtesy = courtesySale,
                                    busy = busy,
                                    method = paymentMethodDraft,
                                    onMethodChanged = { paymentMethodDraft = it },
                                    tendered = tenderedDraft,
                                    onTenderedChanged = { tenderedDraft = it },
                                    back = { checkout = false },
                                    confirm = ::requestConfirm,
                                )
                            } else {
                                CartPanel(
                                    modifier = Modifier.fillMaxSize(),
                                    cart = cart,
                                    discount = discount,
                                    onChange = { cart = it; updateDiscount(null) },
                                    onShowCatalog = if (!isCatalogVisible) { { catalogSplitWeight = 0.6f } } else null,
                                    checkout = ::requestCheckout,
                                )
                            }
                        }
                    }
                }
            } else if (checkout) {
                Checkout(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                    total = chargeCentavos,
                    courtesy = courtesySale,
                    busy = busy,
                    method = paymentMethodDraft,
                    onMethodChanged = { paymentMethodDraft = it },
                    tendered = tenderedDraft,
                    onTenderedChanged = { tenderedDraft = it },
                    back = { checkout = false },
                    confirm = ::requestConfirm,
                )
            } else {
                PortraitTabs(portraitPanel, cart.sumOf { it.quantity }) { portraitPanel = it }
                if (portraitPanel == PortraitPanel.CATALOG) {
                    CatalogPanel(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        categories = categories,
                        selectedCategory = category,
                        onCategory = { category = it },
                        search = search,
                        onSearch = { search = it },
                        products = filtered,
                        onProduct = ::add,
                        openAmountEnabled = openAmountAllowed,
                        onOpenAmount = { pendingCatalogBarcode = null; openAmountRequested = true },
                        openAmountCategories = openAmountCategories,
                        onOpenAmountCategory = { cat ->
                            selectedOpenCategory = cat
                            openAmountRequested = true
                        },
                        onOpenSections = { sectionsRequested = true },
                        hideBarcoded = hideBarcodedProducts,
                        onToggleHideBarcoded = { hideBarcodedProducts = !hideBarcodedProducts },
                        uppercaseNames = uppercaseNames,
                        showSku = showSku,
                    )
                } else {
                    CartPanel(
                        Modifier.weight(1f).fillMaxWidth(),
                        cart,
                        discount,
                        { cart = it; updateDiscount(null) },
                        checkout = ::requestCheckout,
                    )
                }
            }
        }

        if (managerAccessRequested) {
            ManagerAccess(
                users = users,
                repository = repository,
                onDismiss = { managerAccessRequested = false },
                onAuthorized = {
                    managerId = it.id
                    managerAccessRequested = false
                },
            )
        }
        SnackbarHost(
            hostState = feedbackHost,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        )
    }
}

// Provides a draggable splitter between catalog and cart with a quick collapse toggle button.
@Composable
private fun CatalogSplitDivider(
    onDragDelta: (Float) -> Unit,
    onCollapse: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(16.dp)
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    onDragDelta(dragAmount)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        VerticalDivider(
            modifier = Modifier.fillMaxHeight(),
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        )
        Surface(
            onClick = onCollapse,
            shape = MaterialTheme.shapes.extraSmall,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.width(16.dp).height(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    "◀",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// Describes stock freshness without claiming that an offline tablet has global real-time stock.
internal fun inventorySyncLabel(state: SyncStateEntity?, pending: Int, now: Long = System.currentTimeMillis()): String {
    val pendingText = if (pending == 1) "1 cambio local pendiente" else "$pending cambios locales pendientes"
    if (state == null) return "Inventario local · $pendingText"
    if (state.status != "ONLINE" || state.lastSuccessfulAtEpochMillis == null) {
        return "Inventario puede estar desactualizado · $pendingText"
    }
    val minutes = ((now - state.lastSuccessfulAtEpochMillis).coerceAtLeast(0) / 60_000)
    return if (pending > 0) {
        "Base sincronizada hace ${minutes} min · $pendingText"
    } else {
        "Inventario sincronizado hace ${minutes} min"
    }
}

// Avoids inventory copy when the sede is configured as sales-only.
internal fun salesOnlySyncLabel(pending: Int): String {
    val pendingText = if (pending == 1) "1 cambio local pendiente" else "$pending cambios locales pendientes"
    return "Solo venta · $pendingText"
}
