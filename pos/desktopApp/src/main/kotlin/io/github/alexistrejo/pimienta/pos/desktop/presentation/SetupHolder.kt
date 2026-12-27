package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.desktop.sync.DeviceRenameResult
import io.github.alexistrejo.pimienta.pos.desktop.sync.normalizeDeviceName
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

// Configuración state: register toggles and the cached site thresholds (Mobile SetupHolder).
data class SetupUiState(
    val kitchenTicketFilter: Boolean,
    val uppercaseNames: Boolean,
    val showSku: Boolean,
    val highSaleThreshold: Long? = null,
    val highChangeThreshold: Long? = null,
    val policyLoaded: Boolean = false,
)

// Stored device name, its visible code, and whether a rename is still waiting for the server.
data class DeviceNameSnapshot(val name: String, val visibleCode: String, val pending: Boolean)

// Owns register settings and device rename; the name text field itself stays in Compose.
internal class SetupHolder(
    private val ops: SetupOperations,
    private val remote: RemoteOperations,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutableState = MutableStateFlow(
        SetupUiState(
            kitchenTicketFilter = ops.kitchenTicketPrintFilterEnabled(),
            uppercaseNames = ops.salesCardNamesUppercase(),
            showSku = ops.salesCardShowSku(),
        ),
    )
    val state: StateFlow<SetupUiState> = mutableState.asStateFlow()

    // Reads the cached site policy off the UI thread.
    suspend fun loadThresholds() {
        val (sale, change) = withContext(io) { ops.highSaleWarningCentavos() to ops.highChangeWarningCentavos() }
        mutableState.update { it.copy(highSaleThreshold = sale, highChangeThreshold = change, policyLoaded = true) }
    }

    fun setKitchenTicketFilter(enabled: Boolean) {
        mutableState.update { it.copy(kitchenTicketFilter = enabled) }
        ops.setKitchenTicketPrintFilterEnabled(enabled)
    }

    fun setUppercaseNames(enabled: Boolean) {
        mutableState.update { it.copy(uppercaseNames = enabled) }
        ops.setSalesCardNamesUppercase(enabled)
    }

    fun setShowSku(enabled: Boolean) {
        mutableState.update { it.copy(showSku = enabled) }
        ops.setSalesCardShowSku(enabled)
    }

    // A pending local rename wins over the stored device name (production only; training stays local).
    suspend fun loadDeviceName(): DeviceNameSnapshot = withContext(io) {
        val device = ops.device()
        val pending = if (ops.isTrainingMode()) null else remote.pendingDeviceName()
        DeviceNameSnapshot(pending ?: device?.name.orEmpty(), device?.visibleCode.orEmpty(), pending != null)
    }

    suspend fun renameDevice(name: String): DeviceRenameResult = withContext(io) {
        val normalized = normalizeDeviceName(name) ?: return@withContext DeviceRenameResult.Invalid
        if (ops.isTrainingMode()) {
            return@withContext if (ops.renameLocalDevice(normalized)) DeviceRenameResult.Synced else DeviceRenameResult.Invalid
        }
        remote.renameDevice(normalized)
    }
}
