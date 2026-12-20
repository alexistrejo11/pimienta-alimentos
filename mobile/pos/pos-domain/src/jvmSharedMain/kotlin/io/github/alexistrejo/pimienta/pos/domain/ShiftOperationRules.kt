package io.github.alexistrejo.pimienta.pos.domain

// Folio formats printed on tickets and sent to the server. A folio is never reused.
object Folios {
    // Sale folio: device code, first four chars of the shift id, per-shift counter.
    fun sale(visibleCode: String, shiftId: String, folioNumber: Long): String =
        "$visibleCode-${shiftId.take(4).uppercase()}-${folioNumber.toString().padStart(4, '0')}"

    // Withdrawal folio: same shape with the SG prefix and the device event sequence.
    fun withdrawal(visibleCode: String, shiftId: String, eventSequence: Long): String =
        "SG-$visibleCode-${shiftId.take(4).uppercase()}-${eventSequence.toString().padStart(4, '0')}"
}

// Who can sign a cash safeguard withdrawal and when a second tap is the same withdrawal.
object CashWithdrawalRules {
    const val REASON_CASH_SAFEGUARD = "RESGUARDO_EFECTIVO"

    // Window in which an identical withdrawal on the same shift is treated as a repeated tap.
    const val DUPLICATE_WINDOW_MS = 10_000L

    fun canAuthorize(authorizer: LocalUser): Boolean = authorizer.active && authorizer.isManagerOrAdmin

    fun isRepeatedTap(latest: CashWithdrawal?, amountCentavos: Long, authorizerId: String, nowEpochMillis: Long): Boolean =
        latest != null &&
            latest.amountCentavos == amountCentavos &&
            latest.authorizedByUserId == authorizerId &&
            nowEpochMillis - latest.createdAtEpochMillis < DUPLICATE_WINDOW_MS
}

// Post-sale cancellation: only cash sales, only by an active admin, always with a reason.
object SaleCancellationRules {
    fun canCancel(sale: Sale, authorizer: LocalUser, reason: String): Boolean =
        sale.status != "CANCELLED" &&
            sale.paymentMethod == PaymentMethod.CASH.name &&
            reason.isNotBlank() &&
            authorizer.active &&
            authorizer.isAdmin
}

// Local waste (merma) and restock (reposición) movements.
enum class InventoryMovementKind(val code: String, val eventType: String) {
    WASTE("WASTE", "WASTE_RECORDED"),
    RESTOCK("RESTOCK", "RESTOCK_RECORDED");

    // Waste removes units from stock; restock adds them.
    fun quantityDelta(quantity: Int): Int = if (this == WASTE) -quantity else quantity

    companion object {
        // Any code other than WASTE is a restock, matching the stored movementType values.
        fun fromCode(code: String): InventoryMovementKind = if (code == WASTE.code) WASTE else RESTOCK
    }
}

object InventoryMovementRules {
    fun isValid(quantity: Int, reason: String): Boolean = quantity > 0 && reason.isNotBlank()
}

// Blind count and Corte Z approval checks that do not need the database.
object ShiftCloseRules {
    fun isValidCount(totalCentavos: Long): Boolean = totalCentavos >= 0

    fun isValidRejection(note: String): Boolean = note.isNotBlank()

    // Returns the message shown when this user cannot seal the shift, or null when the profile is allowed.
    fun approverProblem(manager: LocalUser): String? = when {
        !manager.active -> "El usuario ${manager.displayName} no se encuentra activo."
        !manager.isManagerOrAdmin -> "El perfil de ${manager.displayName} no tiene permisos de Gerente o Administrador."
        else -> null
    }

    fun wrongPinMessage(manager: LocalUser): String = "PIN de ${manager.displayName} incorrecto."

    const val SEAL_FAILED_MESSAGE =
        "No se pudo sellar el corte: el turno no está activo o los totales del turno no cuadran."
}

// One withdrawal plus the people and queue states already stored on the tablet, for read-only display.
data class WithdrawalDetail(
    val withdrawal: CashWithdrawal,
    val cashier: LocalUser?,
    val authorizer: LocalUser?,
    val printStatus: String?,
    val syncStatus: String?,
)
