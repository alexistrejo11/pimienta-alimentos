package io.github.alexistrejo.pimienta.pos.presentation

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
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

// Devices and status panels: enrolled device row, print queue, and manual sync outcome.
data class DevicesUiState(
    val mode: RuntimeMode,
    val device: DeviceInfo? = null,
    val printJobs: List<PrintJobSummary> = emptyList(),
    val syncing: Boolean = false,
    val syncMessage: String? = null,
) {
    val training: Boolean get() = mode == RuntimeMode.SANDBOX
}

// Owns test print, print-queue drain, and "sync now"; Bluetooth/USB permission prompts stay in the Android panel.
internal class DevicesHolder(
    private val ops: DevicesOperations,
    private val remote: RemoteOperations,
    private val scheduler: TaskScheduler,
    private val diagnostics: DeviceDiagnostics,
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

    // Wakes the print worker for queued tickets and returns the cashier-facing note.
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
}
