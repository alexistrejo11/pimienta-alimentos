package io.github.alexistrejo.pimienta.pos.desktop.ui.sale
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterPreferences
import io.github.alexistrejo.pimienta.pos.desktop.ui.catalog.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.devices.*
import io.github.alexistrejo.pimienta.pos.desktop.ui.manager.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import io.github.alexistrejo.pimienta.pos.hardware.BarcodeScanner
import io.github.alexistrejo.pimienta.pos.domain.*
import io.github.alexistrejo.pimienta.pos.desktop.presentation.PortraitPanel
import io.github.alexistrejo.pimienta.pos.desktop.presentation.SaleHolder
import io.github.alexistrejo.pimienta.pos.desktop.presentation.ScreenPorts
import io.github.alexistrejo.pimienta.pos.desktop.presentation.policyOpenAmountCategories
import kotlinx.coroutines.launch

// Renders a split workspace in landscape and readable alternate panels in portrait.
@Composable
internal fun Sale(
    ports: ScreenPorts,
    shift: Shift,
    cashier: String,
    users: List<LocalUser>,
    products: List<Product>,
    policy: PosPolicy? = null,
    syncState: SyncStatus? = null,
    dark: Boolean,
    onTheme: (Boolean) -> Unit,
    onShiftClosed: () -> Unit,
    scanner: BarcodeScanner? = null,
    printerPreferences: DesktopPrinterPreferences? = null,
) {
    val scope = rememberCoroutineScope()
    val currentUsers by rememberUpdatedState(users)
    val currentPolicy by rememberUpdatedState(policy)
    // The holder owns the sale draft; its snapshot survives rotation and process death.
    val createHolder = { saved: String? ->
        SaleHolder(
            shift = shift,
            ops = ports.sale,
            remote = ports.remote,
            scheduler = ports.scheduler,
            scope = scope,
            users = { currentUsers },
            policy = { currentPolicy },
            io = ports.io,
            restored = saved,
        )
    }
    val holder = rememberSaveable(saver = Saver<SaleHolder, String>(save = { it.snapshot() }, restore = { createHolder(it) })) {
        createHolder(null)
    }
    val ui by holder.state.collectAsState()

    var category by rememberSaveable { mutableStateOf("Todos") }
    var search by rememberSaveable { mutableStateOf("") }
    var catalogSplitWeight by rememberSaveable { mutableFloatStateOf(0.6f) }
    var devicesOpen by rememberSaveable { mutableStateOf(false) }
    var managerAccessRequested by rememberSaveable { mutableStateOf(false) }
    var managerId by rememberSaveable { mutableStateOf<String?>(null) }
    val manager = remember(managerId, users) { users.firstOrNull { it.id == managerId } }
    var discountRequested by rememberSaveable { mutableStateOf(false) }
    var withdrawalRequested by rememberSaveable { mutableStateOf(false) }
    var sectionsRequested by rememberSaveable { mutableStateOf(false) }
    var hideBarcodedProducts by rememberSaveable { mutableStateOf(false) }
    val feedbackHost = remember { SnackbarHostState() }
    val (printerLabel, printerAlert) = rememberLivePrinterStatus(ports.mode, printerPreferences)
    val openAmountAllowed = policy?.allowOpenProducts ?: false
    val openAmountCategories = remember(policy) { policyOpenAmountCategories(policy) }

    LaunchedEffect(holder) { holder.observe() }
    LaunchedEffect(holder) {
        holder.messages.collect { message -> launch { feedbackHost.showSnackbar(message) } }
    }
    // Re-read after leaving the manager panel, where Configuración can change it.
    LaunchedEffect(holder, managerId) { holder.refreshDisplaySettings() }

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

    // Starts the scanner and routes reads through the same catalog resolver as search.
    LaunchedEffect(scanner, holder) {
        scanner ?: return@LaunchedEffect
        scanner.start()
        scanner.events.collect { read ->
            val code = holder.acceptScan(read.rawValue) ?: return@collect
            search = ""
            holder.resolveScan(code)
        }
    }

    val discount = ui.discount
    val checkout = ui.checkout
    val busy = ui.busy

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val landscape = maxWidth > maxHeight
        val saleLayout = saleLayoutFor(maxWidth, maxHeight)
        // The authorized Manager panel or the devices screen replaces the sale workspace.
        if (manager != null) {
            ManagerPanel(
                shift = shift,
                manager = manager,
                users = users,
                products = products,
                pendingEvents = ui.pendingEvents,
                ports = ports,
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
                ports = ports,
                onReturn = { devicesOpen = false },
                returnLabel = "Volver a caja",
            )
        } else SaleLayoutScope(saleLayout) {
            Column(Modifier.fillMaxSize()) {
                StatusBar(
                    cashier = cashier,
                    pending = ui.pendingEvents,
                    syncLabel = if (policy?.stockless == true) salesOnlySyncLabel(ui.pendingEvents) else inventorySyncLabel(syncState, ui.pendingEvents),
                    landscape = landscape,
                    openManager = { managerAccessRequested = true },
                    openDevices = { devicesOpen = true },
                    openWithdrawal = { withdrawalRequested = true },
                    withdrawalEnabled = !checkout && !busy,
                    printerLabel = printerLabel,
                    printerAlert = printerAlert,
                    scannerLabel = "Lector HID",
                    deviceVisibleCode = ui.deviceVisibleCode,
                    onSyncNow = holder::syncCatalogNow,
                    syncBusy = ui.syncBusy,
                    reprintBusy = ui.reprintBusy,
                    onReprintLastTicket = holder::reprintLastTicket,
                    onDiscount = { discountRequested = true },
                    discountEnabled = ui.cart.isNotEmpty() && !checkout && !busy,
                    discountLabel = if (discount == null) "Descuento / cortesía" else "Editar descuento",
                    onClearDiscount = if (discount != null && !checkout && !busy) ({ holder.setDiscount(null) }) else null,
                )
                SaleCompleted(ui.completedFolio) { folio -> holder.dismissCompleted(folio) }
                if (discountRequested) {
                    DiscountAuthorization(
                        users = users,
                        lines = ui.cart,
                        current = discount,
                        verifyPin = ports.pinCheck,
                        training = ports.training,
                        onDismiss = { discountRequested = false },
                        onAuthorized = { holder.setDiscount(it); discountRequested = false },
                    )
                }
                if (withdrawalRequested) {
                    CashWithdrawalAuthorization(
                        users = users,
                        training = ports.training,
                        record = holder::recordWithdrawal,
                        onDismiss = { withdrawalRequested = false },
                        onRecorded = { withdrawalRequested = false },
                    )
                }
                ui.pendingCatalogBarcode?.let { barcode ->
                    PendingCatalogDialog(
                        barcode = barcode,
                        openAmountAvailable = openAmountAllowed,
                        onDismiss = holder::dismissPendingCatalog,
                        onConfirm = { holder.addPendingCatalogLine(barcode, it) },
                        onOpenAmount = holder::openOpenAmount,
                    )
                }
                if (ui.openAmountRequested) {
                    OpenAmountDialog(
                        categories = openAmountCategories,
                        onDismiss = holder::dismissOpenAmount,
                        onConfirm = { category, centavos, concept ->
                            holder.addOpenAmountLine(category, centavos, concept)
                        },
                        initialCategory = ui.selectedOpenCategory
                    )
                }

                ui.highSaleWarningNet?.let { net ->
                    AmountWarningDialog(
                        title = "Total inusualmente alto",
                        amountCentavos = net,
                        reviewLabel = "Revisar venta",
                        onReview = holder::reviewHighSale,
                        onContinue = holder::acceptHighSale,
                    )
                }

                ui.unusualChangeTendered?.let { tendered ->
                    AmountWarningDialog(
                        title = "Cambio inusualmente alto",
                        amountCentavos = SaleCalculator.changeCentavos(tendered, ui.chargeCentavos),
                        reviewLabel = "Corregir",
                        onReview = holder::reviewUnusualChange,
                        onContinue = holder::acceptUnusualChange,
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
                                    onProduct = holder::add,
                                    openAmountEnabled = openAmountAllowed,
                                    onOpenAmount = holder::openOpenAmount,
                                    openAmountCategories = openAmountCategories,
                                    onOpenAmountCategory = holder::openOpenAmountCategory,
                                    onOpenSections = { sectionsRequested = true },
                                    hideBarcoded = hideBarcodedProducts,
                                    onToggleHideBarcoded = { hideBarcodedProducts = !hideBarcodedProducts },
                                    uppercaseNames = ui.uppercaseNames,
                                    showSku = ui.showSku,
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
                                        total = ui.chargeCentavos,
                                        courtesy = ui.courtesySale,
                                        busy = busy,
                                        method = ui.paymentMethod,
                                        onMethodChanged = holder::setPaymentMethod,
                                        tendered = ui.tendered,
                                        onTenderedChanged = holder::setTendered,
                                        back = holder::leaveCheckout,
                                        confirm = holder::requestConfirm,
                                    )
                                } else {
                                    CartPanel(
                                        modifier = Modifier.fillMaxSize(),
                                        cart = ui.cart,
                                        discount = discount,
                                        onChange = holder::updateCart,
                                        onShowCatalog = if (!isCatalogVisible) { { catalogSplitWeight = 0.6f } } else null,
                                        checkout = holder::requestCheckout,
                                    )
                                }
                            }
                        }
                    }
                } else if (checkout) {
                    Checkout(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                        total = ui.chargeCentavos,
                        courtesy = ui.courtesySale,
                        busy = busy,
                        method = ui.paymentMethod,
                        onMethodChanged = holder::setPaymentMethod,
                        tendered = ui.tendered,
                        onTenderedChanged = holder::setTendered,
                        back = holder::leaveCheckout,
                        confirm = holder::requestConfirm,
                    )
                } else {
                    PortraitTabs(ui.portraitPanel, ui.cart.sumOf { it.quantity }, holder::showPortraitPanel)
                    if (ui.portraitPanel == PortraitPanel.CATALOG) {
                        CatalogPanel(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            categories = categories,
                            selectedCategory = category,
                            onCategory = { category = it },
                            search = search,
                            onSearch = { search = it },
                            products = filtered,
                            onProduct = holder::add,
                            openAmountEnabled = openAmountAllowed,
                            onOpenAmount = holder::openOpenAmount,
                            openAmountCategories = openAmountCategories,
                            onOpenAmountCategory = holder::openOpenAmountCategory,
                            onOpenSections = { sectionsRequested = true },
                            hideBarcoded = hideBarcodedProducts,
                            onToggleHideBarcoded = { hideBarcodedProducts = !hideBarcodedProducts },
                            uppercaseNames = ui.uppercaseNames,
                            showSku = ui.showSku,
                        )
                    } else {
                        CartPanel(
                            Modifier.weight(1f).fillMaxWidth(),
                            ui.cart,
                            discount,
                            holder::updateCart,
                            checkout = holder::requestCheckout,
                        )
                    }
                }
            }
        }

        // Manager PIN check; the cashier session stays open underneath.
        if (managerAccessRequested) {
            ManagerAccess(
                users = users,
                verifyPin = ports.pinCheck,
                training = ports.training,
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
internal fun inventorySyncLabel(state: SyncStatus?, pending: Int, now: Long = System.currentTimeMillis()): String {
    val pendingText = if (pending == 1) "1 cambio local pendiente" else "$pending cambios locales pendientes"
    if (state == null) return "Inventario local · $pendingText"
    val lastSuccess = state.lastSuccessfulAtEpochMillis
    if (state.status != "ONLINE" || lastSuccess == null) {
        return "Inventario puede estar desactualizado · $pendingText"
    }
    val minutes = ((now - lastSuccess).coerceAtLeast(0) / 60_000)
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
