package io.github.alexistrejo.pimienta.pos.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftOperationRulesTest {
    private val admin = LocalUser("a1", "Admin", "ADMIN", "hash", true)
    private val manager = LocalUser("m1", "Gerente", "MANAGER", "hash", true)
    private val cashier = LocalUser("c1", "Cajero", "CASHIER", "hash", true)
    private val inactiveManager = manager.copy(id = "m2", active = false)

    @Test
    fun foliosKeepTheirPrintedFormat() {
        assertEquals("T01-ABCD-0007", Folios.sale("T01", "abcd-1234", 7))
        assertEquals("SG-T01-ABCD-0042", Folios.withdrawal("T01", "abcd-1234", 42))
        assertEquals("T01-AB-12345", Folios.sale("T01", "ab", 12_345))
    }

    @Test
    fun onlyActiveManagersOrAdminsSignWithdrawals() {
        assertTrue(CashWithdrawalRules.canAuthorize(manager))
        assertTrue(CashWithdrawalRules.canAuthorize(admin))
        assertFalse(CashWithdrawalRules.canAuthorize(cashier))
        assertFalse(CashWithdrawalRules.canAuthorize(inactiveManager))
    }

    @Test
    fun identicalWithdrawalWithinWindowIsARepeatedTap() {
        val latest = withdrawal(amount = 50_000, authorizer = "m1", createdAt = 1_000)
        assertTrue(CashWithdrawalRules.isRepeatedTap(latest, 50_000, "m1", 1_000 + CashWithdrawalRules.DUPLICATE_WINDOW_MS - 1))
        assertFalse(CashWithdrawalRules.isRepeatedTap(latest, 50_000, "m1", 1_000 + CashWithdrawalRules.DUPLICATE_WINDOW_MS))
        assertFalse(CashWithdrawalRules.isRepeatedTap(latest, 40_000, "m1", 1_500))
        assertFalse(CashWithdrawalRules.isRepeatedTap(latest, 50_000, "a1", 1_500))
        assertFalse(CashWithdrawalRules.isRepeatedTap(null, 50_000, "m1", 1_500))
    }

    @Test
    fun onlyAdminsCancelConfirmedCashSalesWithAReason() {
        val cashSale = sale(method = "CASH")
        assertTrue(SaleCancellationRules.canCancel(cashSale, admin, "Error de cobro"))
        assertFalse(SaleCancellationRules.canCancel(cashSale, manager, "Error de cobro"))
        assertFalse(SaleCancellationRules.canCancel(cashSale, admin.copy(active = false), "Error de cobro"))
        assertFalse(SaleCancellationRules.canCancel(cashSale, admin, "  "))
        assertFalse(SaleCancellationRules.canCancel(sale(method = "EXTERNAL_CARD_MP"), admin, "Error"))
        assertFalse(SaleCancellationRules.canCancel(cashSale.copy(status = "CANCELLED"), admin, "Error"))
    }

    @Test
    fun inventoryMovementKindsMapToStoredCodesAndEvents() {
        assertEquals(-3, InventoryMovementKind.WASTE.quantityDelta(3))
        assertEquals(3, InventoryMovementKind.RESTOCK.quantityDelta(3))
        assertEquals("WASTE_RECORDED", InventoryMovementKind.fromCode("WASTE").eventType)
        assertEquals("RESTOCK_RECORDED", InventoryMovementKind.fromCode("RESTOCK").eventType)
        assertTrue(InventoryMovementRules.isValid(1, "Caducado"))
        assertFalse(InventoryMovementRules.isValid(0, "Caducado"))
        assertFalse(InventoryMovementRules.isValid(1, " "))
    }

    @Test
    fun shiftCloseApproverMustBeActiveManagerOrAdmin() {
        assertNull(ShiftCloseRules.approverProblem(manager))
        assertNull(ShiftCloseRules.approverProblem(admin))
        assertEquals("El usuario Gerente no se encuentra activo.", ShiftCloseRules.approverProblem(inactiveManager))
        assertEquals(
            "El perfil de Cajero no tiene permisos de Gerente o Administrador.",
            ShiftCloseRules.approverProblem(cashier),
        )
        assertEquals("PIN de Gerente incorrecto.", ShiftCloseRules.wrongPinMessage(manager))
    }

    @Test
    fun blindCountAndRejectionInputs() {
        assertTrue(ShiftCloseRules.isValidCount(0))
        assertFalse(ShiftCloseRules.isValidCount(-1))
        assertTrue(ShiftCloseRules.isValidRejection("Faltan $100"))
        assertFalse(ShiftCloseRules.isValidRejection(" "))
    }

    private fun withdrawal(amount: Long, authorizer: String, createdAt: Long) = CashWithdrawal(
        id = "w1",
        folio = "SG-T01-ABCD-0001",
        shiftId = "s1",
        cashierId = "c1",
        amountCentavos = amount,
        reason = CashWithdrawalRules.REASON_CASH_SAFEGUARD,
        authorizedByUserId = authorizer,
        authorizedByRole = "MANAGER",
        createdAtEpochMillis = createdAt,
    )

    private fun sale(method: String) = Sale(
        id = "sale-1",
        folio = "T01-ABCD-0001",
        shiftId = "s1",
        cashierId = "c1",
        grossCentavos = 2_000,
        discountCentavos = 0,
        totalCentavos = 2_000,
        paymentMethod = method,
        tenderedCentavos = 2_000,
        changeCentavos = 0,
        confirmedAtEpochMillis = 0,
    )
}
