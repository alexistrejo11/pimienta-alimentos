package io.github.alexistrejo.pimienta.pos.desktop.presentation

import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Shift
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// PIN step, assignee preselection, shift opening, and restore behavior of AccessHolder against in-memory ports.
class AccessHolderTest {

    private val manager = testManager
    private val otherManager = LocalUser("user-mgr-2", "Gerente Ana", "MANAGER", "hash", true)
    private val cashier = LocalUser("user-cashier-1", "Cajero Pedro", "CASHIER", "hash", true)
    private val users = listOf(otherManager, cashier, manager)

    private val ops = FakeShiftOpeningOperations()
    private val scheduler = RecordingScheduler()

    private fun holder(scope: CoroutineScope, restored: String? = null) = AccessHolder(
        ops = ops,
        scheduler = scheduler,
        scope = scope,
        io = Dispatchers.Unconfined,
        restored = restored,
        defaultAuthorizerId = manager.id,
    )

    @Test
    fun startsOnPinStepWithDefaultAuthorizer() = holderTest { scope ->
        val state = holder(scope).state.value
        assertEquals(AccessStage.AUTHENTICATE_AUTHORIZER, state.stage)
        assertEquals(manager.id, state.selectedAuthorizerId)
    }

    @Test
    fun wrongPinStaysOnPinStep() = holderTest { scope ->
        val access = holder(scope)
        access.setPin("9999")

        access.verifyAuthorizer(manager, users)
        settle()

        val state = access.state.value
        assertEquals(AccessStage.AUTHENTICATE_AUTHORIZER, state.stage)
        assertEquals("El PIN no corresponde al perfil seleccionado.", state.error)
        assertFalse(state.busy)
        assertNull(state.authenticatedAuthorizerId)
    }

    @Test
    fun missingAuthorizerShowsErrorWithoutCheckingPin() = holderTest { scope ->
        val access = holder(scope)

        access.verifyAuthorizer(null, users)
        settle()

        assertEquals("Selecciona un perfil de Gerente o Administrador.", access.state.value.error)
        assertEquals(0, ops.pinChecks)
    }

    @Test
    fun validPinMovesToAssigneeStepAndPreselectsAuthorizer() = holderTest { scope ->
        val access = holder(scope)
        access.setPin("1234")

        access.verifyAuthorizer(manager, users)
        settle()

        val state = access.state.value
        assertEquals(AccessStage.SELECT_ASSIGNEE_AND_CASH, state.stage)
        assertEquals(manager.id, state.authenticatedAuthorizerId)
        assertEquals(manager.id, state.selectedAssigneeId)
        assertNull(state.error)
    }

    @Test
    fun changeAuthorizerClearsPinAndVerification() = holderTest { scope ->
        val access = holder(scope)
        access.setPin("1234")
        access.verifyAuthorizer(manager, users)
        settle()

        access.changeAuthorizer()

        val state = access.state.value
        assertEquals(AccessStage.AUTHENTICATE_AUTHORIZER, state.stage)
        assertNull(state.authenticatedAuthorizerId)
        assertEquals("", state.pin)
    }

    @Test
    fun openShiftHandsShiftToSessionAndSchedulesSync() = holderTest { scope ->
        val access = holder(scope)
        access.setOpening("500")
        var opened: Shift? = null

        access.openShift(cashier, { opened = it }, { error -> throw AssertionError(error) })
        settle()

        assertEquals(cashier.id, opened?.cashierId)
        assertEquals(50_000L, opened?.openingCashCentavos)
        assertEquals(listOf(cashier.id to 50_000L), ops.opened)
        assertEquals(1, scheduler.syncs)
        assertFalse(access.state.value.busy)
    }

    @Test
    fun invalidOpeningCashIsRejectedWithoutWriting() = holderTest { scope ->
        val access = holder(scope)
        access.setOpening("abc")

        access.openShift(cashier, { throw AssertionError("must not open") }, { throw AssertionError(it) })
        settle()

        assertEquals("Ingresa un fondo inicial válido.", access.state.value.error)
        assertTrue(ops.opened.isEmpty())
        assertEquals(0, scheduler.syncs)
    }

    @Test
    fun localOpenFailureReportsErrorWithoutSync() = holderTest { scope ->
        ops.openFails = true
        val access = holder(scope)
        access.setOpening("100")
        var reported: String? = null

        access.openShift(cashier, { throw AssertionError("must not open") }, { reported = it })
        settle()

        assertEquals("No se pudo abrir el turno local.", reported)
        assertEquals("No se pudo abrir el turno local.", access.state.value.error)
        assertEquals(0, scheduler.syncs)
    }

    @Test
    fun snapshotRestoresWizardDraft() = holderTest { scope ->
        val original = holder(scope)
        original.setPin("1234")
        original.verifyAuthorizer(manager, users)
        settle()
        original.selectAssignee(cashier.id)
        original.setOpening("250")

        val restored = holder(scope, original.snapshot()).state.value

        assertEquals(AccessStage.SELECT_ASSIGNEE_AND_CASH, restored.stage)
        assertEquals(manager.id, restored.authenticatedAuthorizerId)
        assertEquals(cashier.id, restored.selectedAssigneeId)
        assertEquals("250", restored.opening)
        assertFalse(restored.busy)
    }
}

// Accepts PIN "1234" and opens a shift in memory unless told to fail.
internal class FakeShiftOpeningOperations : ShiftOpeningOperations {
    var pinChecks = 0
    var openFails = false
    val opened = mutableListOf<Pair<String, Long>>()

    override suspend fun authenticate(userId: String, pin: String): Boolean {
        pinChecks++
        return pin == "1234"
    }

    override suspend fun openShift(userId: String, openingCashCentavos: Long): Shift? {
        if (openFails) return null
        opened += userId to openingCashCentavos
        return Shift("shift-${opened.size}", "device-1", "site-1", userId, openingCashCentavos, 0L, "OPEN", 1L)
    }
}
