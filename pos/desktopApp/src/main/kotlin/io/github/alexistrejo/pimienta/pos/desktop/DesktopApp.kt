package io.github.alexistrejo.pimienta.pos.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.alexistrejo.pimienta.pos.desktop.app.DesktopAppContainer
import io.github.alexistrejo.pimienta.pos.desktop.app.repository
import io.github.alexistrejo.pimienta.pos.desktop.app.screenPorts
import io.github.alexistrejo.pimienta.pos.desktop.session.DesktopSessionEnvironment
import io.github.alexistrejo.pimienta.pos.desktop.session.SessionCoordinator
import io.github.alexistrejo.pimienta.pos.desktop.session.SessionDestination
import io.github.alexistrejo.pimienta.pos.desktop.ui.devices.DevicesScreen
import io.github.alexistrejo.pimienta.pos.desktop.ui.manager.ManagerAccess
import io.github.alexistrejo.pimienta.pos.desktop.ui.manager.ManagerPanel
import io.github.alexistrejo.pimienta.pos.desktop.ui.sale.Sale
import io.github.alexistrejo.pimienta.pos.desktop.ui.setup.Access
import io.github.alexistrejo.pimienta.pos.desktop.ui.setup.EnrollmentScreen
import io.github.alexistrejo.pimienta.pos.desktop.ui.setup.Loading
import io.github.alexistrejo.pimienta.pos.desktop.ui.setup.RuntimeModeBanner
import io.github.alexistrejo.pimienta.pos.hardware.BarcodeScanner

// Renders the root screen for the current session state and forwards user events to the coordinator
// (Mobile PosApp).
@Composable
internal fun PosApp(
    container: DesktopAppContainer,
    scanner: BarcodeScanner,
    dark: Boolean,
    onTheme: (Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val coordinator = remember { SessionCoordinator(scope, DesktopSessionEnvironment(container)) }
    val state by coordinator.state.collectAsState()
    // Recreated after mode switches so queries hit the newly selected database.
    val repository = remember(state.mode) { container.repository(state.mode) }
    // Screens get narrow ports and build their own holders; none of them sees the repository.
    val ports = remember(repository) { container.screenPorts(repository) }
    // Manager opened from the mode banner, without a cashier session.
    var standaloneManagerId by rememberSaveable { mutableStateOf<String?>(null) }
    val standaloneManager = remember(standaloneManagerId, state.users) { state.users.firstOrNull { it.id == standaloneManagerId } }
    var managerAccessOpen by rememberSaveable { mutableStateOf(false) }
    var devicesOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(coordinator) { coordinator.start() }

    if (managerAccessOpen) {
        ManagerAccess(
            users = state.users,
            verifyPin = ports.pinCheck,
            training = ports.training,
            onDismiss = { managerAccessOpen = false },
            onAuthorized = { authed ->
                managerAccessOpen = false
                standaloneManagerId = authed.id
            },
        )
    }

    // HID wedge must not intercept Enter while the enrollment form is visible.
    LaunchedEffect(scanner, state.initialized, state.showEnrollment) {
        if (state.initialized && !state.showEnrollment) scanner.start() else scanner.stop()
    }

    Column(Modifier.fillMaxSize()) {
        if (state.shift == null) {
            RuntimeModeBanner(
                mode = state.mode,
                dark = dark,
                onTheme = onTheme,
                requiresPinForSwitch = state.requiresPinForSwitch,
                authorizers = state.switchAuthorizers,
                onSwitchRequested = coordinator::switchMode,
                onResetDemo = if (state.canResetTrainingDemo) {
                    { coordinator.resetTrainingDemo() }
                } else {
                    null
                },
                availableUpdateVersionName = state.availableUpdateVersionName,
                onForceSync = { coordinator.syncNow() },
                onOpenManager = { managerAccessOpen = true },
                onOpenDevices = { devicesOpen = true },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val activeStandaloneManager = standaloneManager
            if (activeStandaloneManager != null) {
                ManagerPanel(
                    shift = state.shift,
                    manager = activeStandaloneManager,
                    users = state.users,
                    products = state.products,
                    pendingEvents = state.pendingEventsCount,
                    ports = ports,
                    dark = dark,
                    onTheme = onTheme,
                    onReturnToSale = { standaloneManagerId = null },
                    onShiftClosed = {
                        coordinator.onShiftClosed()
                        standaloneManagerId = null
                    },
                )
            } else if (devicesOpen) {
                DevicesScreen(
                    ports = ports,
                    onReturn = { devicesOpen = false },
                    returnLabel = if (state.shift != null) "Volver a caja" else "Volver",
                )
            } else when (val destination = state.destination) {
                is SessionDestination.Loading -> Loading(destination.message, { coordinator.reload() })
                SessionDestination.Enrollment ->
                    EnrollmentScreen(
                        busy = state.enrolling,
                        error = state.enrollmentErrorMessage,
                    ) { code, name -> coordinator.enroll(code, name) }
                is SessionDestination.WaitingForCatalog -> Loading(
                    message = destination.message,
                    reload = { coordinator.syncNow(markCatalogSyncAttempted = true) },
                    onResetEnrollment = if (destination.canResetEnrollment) {
                        { coordinator.requestReenrollment() }
                    } else {
                        null
                    },
                )
                SessionDestination.Access -> Access(
                    users = state.users,
                    ports = ports,
                    notice = state.notice,
                    mode = state.mode,
                    opened = coordinator::onShiftOpened,
                    message = coordinator::showNotice,
                )
                is SessionDestination.Sale -> Sale(
                    ports = ports,
                    shift = destination.shift,
                    cashier = state.users.firstOrNull { it.id == destination.shift.cashierId }?.displayName ?: "Cajero",
                    users = state.users,
                    products = state.products,
                    policy = state.policy,
                    syncState = state.syncState,
                    dark = dark,
                    onTheme = onTheme,
                    onShiftClosed = { coordinator.onShiftClosed() },
                    scanner = scanner,
                    printerPreferences = container.printerPreferences,
                )
            }
        }
    }
}
