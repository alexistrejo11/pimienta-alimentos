package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.data.sync.TaskScheduler
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.Shift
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

// Represents the stages of the multi-step shift opening flow.
internal enum class AccessStage {
    AUTHENTICATE_AUTHORIZER,
    SELECT_ASSIGNEE_AND_CASH,
}

// Active managers and admins eligible to authorize shift opening.
internal fun shiftAuthorizers(users: List<LocalUser>): List<LocalUser> = users.filter { it.active && it.isManagerOrAdmin }

// Determines which users can be assigned a shift based on the authenticated authorizer's role.
internal fun allowedShiftAssignees(authorizer: LocalUser, users: List<LocalUser>): List<LocalUser> {
    val activeUsers = users.filter { it.active }
    return if (authorizer.isAdmin) {
        // Admin can assign the shift to any active profile.
        activeUsers
    } else {
        // Managers can only assign shifts to themselves or cashiers (not other managers or admins).
        activeUsers.filter { it.id == authorizer.id || !it.isManagerOrAdmin }
    }
}

// Abrir turno state: authorizer PIN step, then assignee and opening cash. Users are resolved by id in the screen.
internal data class AccessUiState(
    val stage: AccessStage = AccessStage.AUTHENTICATE_AUTHORIZER,
    val selectedAuthorizerId: String? = null,
    val authenticatedAuthorizerId: String? = null,
    val pin: String = "",
    val selectedAssigneeId: String? = null,
    val opening: String = "",
    // Blocks repeated taps while the PIN check or the local shift write is running.
    val busy: Boolean = false,
    val error: String? = null,
)

// Owns the shift-opening wizard: verifies the authorizer PIN, opens the local shift, and asks the scheduler to sync.
internal class AccessHolder(
    private val ops: ShiftOpeningOperations,
    private val scheduler: TaskScheduler,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    restored: String? = null,
    defaultAuthorizerId: String? = null,
) {
    private val mutableState = MutableStateFlow(restore(restored) ?: AccessUiState(selectedAuthorizerId = defaultAuthorizerId))
    val state: StateFlow<AccessUiState> = mutableState.asStateFlow()

    fun selectAuthorizer(id: String) = mutableState.update { it.copy(selectedAuthorizerId = id) }
    fun setPin(pin: String) = mutableState.update { it.copy(pin = pin) }
    fun selectAssignee(id: String) = mutableState.update { it.copy(selectedAssigneeId = id) }
    fun setOpening(opening: String) = mutableState.update { it.copy(opening = opening) }

    // Returns to step 1 and discards the verified authorizer and the typed PIN.
    fun changeAuthorizer() = mutableState.update {
        it.copy(stage = AccessStage.AUTHENTICATE_AUTHORIZER, authenticatedAuthorizerId = null, pin = "", error = null)
    }

    // Checks the authorizer PIN; on success preselects the authorizer (or the first allowed profile) as assignee.
    fun verifyAuthorizer(authorizer: LocalUser?, users: List<LocalUser>) {
        if (authorizer == null) {
            mutableState.update { it.copy(error = "Selecciona un perfil de Gerente o Administrador.") }
            return
        }
        scope.launch {
            mutableState.update { it.copy(busy = true, error = null) }
            val pin = state.value.pin
            val valid = withContext(io) { ops.authenticate(authorizer.id, pin) }
            if (!valid) {
                mutableState.update { it.copy(busy = false, error = "El PIN no corresponde al perfil seleccionado.") }
            } else {
                val allowed = allowedShiftAssignees(authorizer, users)
                mutableState.update {
                    it.copy(
                        busy = false,
                        authenticatedAuthorizerId = authorizer.id,
                        selectedAssigneeId = (allowed.firstOrNull { user -> user.id == authorizer.id } ?: allowed.firstOrNull())?.id,
                        stage = AccessStage.SELECT_ASSIGNEE_AND_CASH,
                        error = null,
                    )
                }
            }
        }
    }

    // Opens the local shift for the assignee; on success schedules a sync before handing the shift to the session.
    fun openShift(assignee: LocalUser?, onOpened: (Shift) -> Unit, onFailure: (String) -> Unit) {
        val current = state.value
        if (current.busy) return
        val cash = Money.fromInput(current.opening) ?: -1L
        if (cash < 0) {
            mutableState.update { it.copy(error = "Ingresa un fondo inicial válido.") }
            return
        }
        if (assignee == null) {
            mutableState.update { it.copy(error = "Selecciona la persona a la que se asignará el turno.") }
            return
        }
        mutableState.update { it.copy(busy = true) }
        scope.launch {
            mutableState.update { it.copy(error = null) }
            val shift = withContext(io) { ops.openShift(assignee.id, cash) }
            mutableState.update { it.copy(busy = false) }
            if (shift != null) {
                scheduler.enqueueSync()
                onOpened(shift)
            } else {
                val error = "No se pudo abrir el turno local."
                mutableState.update { it.copy(error = error) }
                onFailure(error)
            }
        }
    }

    // Serialized wizard draft that survives rotation and process death.
    fun snapshot(): String {
        val current = state.value
        return Json.encodeToString(
            AccessSnapshot.serializer(),
            AccessSnapshot(
                stage = current.stage.name,
                selectedAuthorizerId = current.selectedAuthorizerId,
                authenticatedAuthorizerId = current.authenticatedAuthorizerId,
                pin = current.pin,
                selectedAssigneeId = current.selectedAssigneeId,
                opening = current.opening,
                error = current.error,
            ),
        )
    }

    private fun restore(restored: String?): AccessUiState? {
        val saved = restored?.let { runCatching { Json.decodeFromString(AccessSnapshot.serializer(), it) }.getOrNull() }
            ?: return null
        return AccessUiState(
            stage = runCatching { AccessStage.valueOf(saved.stage) }.getOrDefault(AccessStage.AUTHENTICATE_AUTHORIZER),
            selectedAuthorizerId = saved.selectedAuthorizerId,
            authenticatedAuthorizerId = saved.authenticatedAuthorizerId,
            pin = saved.pin,
            selectedAssigneeId = saved.selectedAssigneeId,
            opening = saved.opening,
            error = saved.error,
        )
    }
}

// Saveable form of the Abrir turno wizard; users are re-resolved by id from the session.
@Serializable
internal data class AccessSnapshot(
    val stage: String = AccessStage.AUTHENTICATE_AUTHORIZER.name,
    val selectedAuthorizerId: String? = null,
    val authenticatedAuthorizerId: String? = null,
    val pin: String = "",
    val selectedAssigneeId: String? = null,
    val opening: String = "",
    val error: String? = null,
)
