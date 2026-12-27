package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterLink
import io.github.alexistrejo.pimienta.pos.desktop.printing.DesktopPrinterTarget
import io.github.alexistrejo.pimienta.pos.desktop.printing.DeviceStatusLine
import io.github.alexistrejo.pimienta.pos.desktop.printing.desktopPrinterStatusLine
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.PrintJobSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Saved printer, the queues and ports this PC offers, and the status row built from them.
data class PrinterSetupState(
    val target: DesktopPrinterTarget? = null,
    val spoolerPrinters: List<String> = emptyList(),
    val ports: List<String> = emptyList(),
    val line: DeviceStatusLine? = null,
)

// Devices and status panels: enrolled device row, print queue, printer choice and manual sync outcome.
data class DevicesUiState(
    val mode: RuntimeMode,
    val device: DeviceInfo? = null,
    val printJobs: List<PrintJobSummary> = emptyList(),
    val syncing: Boolean = false,
    val syncMessage: String? = null,
    val printer: PrinterSetupState = PrinterSetupState(),
) {
    val training: Boolean get() = mode == RuntimeMode.SANDBOX
}

// Owns test print, print-queue drain and "sync now" (Mobile DevicesHolder), plus the Desktop printer choice
// that replaces Mobile's USB/Bluetooth prompts.
internal class DevicesHolder(
    private val ops: DevicesOperations,
    private val remote: RemoteOperations,
    private val scheduler: TaskScheduler,
    private val diagnostics: DeviceDiagnostics,
    private val printer: PrinterSetupOperations,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutableState = MutableStateFlow(DevicesUiState(mode = ops.mode()))
    val state: StateFlow<DevicesUiState> = mutableState.asStateFlow()

    suspend fun loadDevice() {
        val device = withContext(io) { ops.device() }
        mutableState.update { it.copy(device = device) }
    }

    fun refreshPrintJobs() {
        scope.launch {
            val jobs = withContext(io) { ops.pendingPrintJobs() }
            mutableState.update { it.copy(printJobs = jobs) }
        }
    }

    // Wakes the print scheduler for queued tickets and returns the cashier-facing note.
    fun retryPendingPrints(): String {
        scheduler.enqueuePrint()
        refreshPrintJobs()
        return "Reintentando los tickets pendientes."
    }

    // Prints a test ticket that never touches sales or pending events.
    suspend fun printTestTicket(): String = diagnostics.printTestTicket()

    // Foreground push+pull; training never talks to the backend.
    fun syncNow() {
        val current = state.value
        if (current.syncing) return
        if (current.mode != RuntimeMode.PRODUCTION) {
            mutableState.update { it.copy(syncMessage = "Sandbox no envía eventos al backend.") }
            return
        }
        mutableState.update { it.copy(syncing = true, syncMessage = "Sincronizando…") }
        scope.launch {
            val message = withContext(io) { remote.syncNow() }
            mutableState.update { it.copy(syncing = false, syncMessage = syncSuccessMark(message)) }
        }
    }

    // Re-reads the saved printer and the OS candidates, then rebuilds the status row.
    suspend fun refreshPrinter() {
        val next = withContext(io) {
            val target = printer.target()
            val spooler = printer.spoolerPrinters()
            val ports = printer.ports()
            val access = target?.takeIf { it.link == DesktopPrinterLink.PORT }?.let { printer.portAccess(it.name) }
            PrinterSetupState(target, spooler, ports, desktopPrinterStatusLine(target, state.value.training, spooler, access))
        }
        mutableState.update { it.copy(printer = next) }
    }

    // Saves the chosen queue or port and wakes the print scheduler so pending tickets go out.
    fun choosePrinter(target: DesktopPrinterTarget): String {
        printer.save(target)
        scheduler.enqueuePrint()
        scope.launch { refreshPrinter() }
        return when (target.link) {
            DesktopPrinterLink.SPOOLER -> "Listo: se imprimirá en la cola ${target.name}."
            DesktopPrinterLink.PORT -> "Listo: se imprimirá por el puerto ${target.name}."
        }
    }

    // Forgets the saved printer; training falls back to the simulated printer, production keeps tickets pending.
    fun clearPrinter(): String {
        printer.clear()
        scope.launch { refreshPrinter() }
        return "Se quitó la impresora de esta caja."
    }
}
