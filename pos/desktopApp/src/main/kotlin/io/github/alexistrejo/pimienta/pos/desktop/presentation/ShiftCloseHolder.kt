package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Blind-count workflow before a shift is sealed.
enum class CountStage { OPEN, COUNTING, VALIDATION, COMPLETED }

// Corte Z state: the live breakdown plus the blind count and approval dialog (Mobile ShiftCloseHolder).
// The rejection reason is a text field, so it stays in Compose and is passed to reject().
data class ShiftCloseUiState(
    val breakdown: ShiftCloseBreakdown? = null,
    val stage: CountStage = CountStage.COUNTING,
    val count: String = "",
    val attemptId: String? = null,
    val attempt: CashCountAttempt? = null,
    val message: String? = null,
    val pinRequested: Boolean = false,
    val printSummaryTicket: Boolean = true,
    // Blocks repeated clicks on count submission and close approval while one is still saving.
    val working: Boolean = false,
)

// Owns the blind count, rejection, and manager approval; asks the scheduler to print and sync.
internal class ShiftCloseHolder(
    private val shift: Shift,
    private val ops: ShiftCloseOperations,
    private val scheduler: TaskScheduler,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    restored: String? = null,
) {
    private val mutableState = MutableStateFlow(restore(restored))
    val state: StateFlow<ShiftCloseUiState> = mutableState.asStateFlow()

    // Reloads the breakdown and, after a restore, the attempt that was waiting for validation.
    suspend fun refresh() {
        val breakdown = withContext(io) { ops.shiftCloseBreakdown(shift) }
        mutableState.update { it.copy(breakdown = breakdown) }
        val current = state.value
        if (current.attempt == null && (current.attemptId != null || current.stage != CountStage.COUNTING)) {
            val attempt = withContext(io) {
                val attempts = ops.cashCounts(shift.id)
                if (current.attemptId != null) attempts.firstOrNull { it.id == current.attemptId } else attempts.firstOrNull()
            }
            mutableState.update { it.copy(attempt = attempt) }
        }
    }

    fun setCount(count: String) = mutableState.update { it.copy(count = count) }
    fun setPrintSummaryTicket(print: Boolean) = mutableState.update { it.copy(printSummaryTicket = print) }
    fun requestPin() = mutableState.update { it.copy(pinRequested = true) }
    fun dismissPin() = mutableState.update { it.copy(pinRequested = false) }

    // Cancelling the count discards the draft so reopening starts a clean blind count.
    fun resetDialog() = mutableState.update { ShiftCloseUiState(breakdown = it.breakdown) }

    // Saves the blind count and moves to manager validation.
    fun submit() {
        val current = state.value
        if (current.working) return
        val amount = Money.fromInput(current.count)
        if (amount == null || amount < 0) {
            mutableState.update { it.copy(message = "Captura un conteo válido.") }
            return
        }
        mutableState.update { it.copy(working = true) }
        scope.launch {
            val result = withContext(io) { ops.submitCashCount(shift, amount, "total=$amount") }
            if (result == null) {
                mutableState.update { it.copy(working = false, message = "No se pudo guardar el conteo local.") }
            } else {
                mutableState.update { it.copy(working = false, attempt = result, attemptId = result.id, stage = CountStage.VALIDATION) }
                scheduler.enqueueSync()
                refresh()
            }
        }
    }

    // Returns the count to the cashier; false when the mandatory reason is missing.
    fun reject(reason: String): Boolean {
        if (reason.isBlank()) {
            mutableState.update { it.copy(message = "Escribe un motivo de corrección.") }
            return false
        }
        val attempt = state.value.attempt
        scope.launch {
            withContext(io) { attempt?.let { ops.rejectCashCount(it.id, reason) } }
            mutableState.update {
                it.copy(
                    attempt = null,
                    attemptId = null,
                    count = "",
                    message = "Conteo devuelto a corrección. Ingresa el nuevo conteo físico.",
                    stage = CountStage.COUNTING,
                )
            }
            refresh()
        }
        return true
    }

    // Seals the shift after the PIN dialog already verified the signing manager.
    fun approve(manager: LocalUser, pin: String) {
        val current = state.value
        if (current.working) return
        val attempt = current.attempt ?: return
        mutableState.update { it.copy(working = true) }
        scope.launch {
            val result = withContext(io) { ops.approveShiftClose(shift, attempt, manager, pin, current.printSummaryTicket) }
            mutableState.update { it.copy(working = false, pinRequested = false) }
            result.onSuccess {
                scheduler.enqueuePrint()
                scheduler.enqueueSync()
                mutableState.update { it.copy(stage = CountStage.COMPLETED) }
                refresh()
            }.onFailure { error ->
                mutableState.update { it.copy(message = error.message ?: "No se pudo cerrar el turno.") }
            }
        }
    }

    // Serialized dialog draft; on Desktop it only lives as long as the window.
    fun snapshot(): String {
        val current = state.value
        return Json.encodeToString(
            ShiftCloseSnapshot.serializer(),
            ShiftCloseSnapshot(
                stage = current.stage.name,
                count = current.count,
                attemptId = current.attemptId,
                message = current.message,
                pinRequested = current.pinRequested,
                printSummaryTicket = current.printSummaryTicket,
            ),
        )
    }

    // Rebuilds the dialog state from a snapshot; a broken snapshot starts a clean count.
    private fun restore(restored: String?): ShiftCloseUiState {
        val saved = restored?.let { runCatching { Json.decodeFromString(ShiftCloseSnapshot.serializer(), it) }.getOrNull() }
            ?: return ShiftCloseUiState()
        return ShiftCloseUiState(
            stage = runCatching { CountStage.valueOf(saved.stage) }.getOrDefault(CountStage.COUNTING),
            count = saved.count,
            attemptId = saved.attemptId,
            message = saved.message,
            pinRequested = saved.pinRequested,
            printSummaryTicket = saved.printSummaryTicket,
        )
    }
}

// Saveable form of the Corte Z dialog; the attempt is reloaded from the database by id.
@Serializable
internal data class ShiftCloseSnapshot(
    val stage: String = CountStage.COUNTING.name,
    val count: String = "",
    val attemptId: String? = null,
    val message: String? = null,
    val pinRequested: Boolean = false,
    val printSummaryTicket: Boolean = true,
)
