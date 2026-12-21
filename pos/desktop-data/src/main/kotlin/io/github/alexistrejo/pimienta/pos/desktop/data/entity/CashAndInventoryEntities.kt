package io.github.alexistrejo.pimienta.pos.desktop.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Stores an immutable cash safeguard withdrawal recorded during an open shift.
@Entity(tableName = "cash_withdrawal", indices = [Index(value = ["folio"], unique = true), Index(value = ["shiftId"])])
data class CashWithdrawalEntity(
    @PrimaryKey val id: String,
    val folio: String,
    val shiftId: String,
    val cashierId: String,
    val amountCentavos: Long,
    val reason: String,
    val authorizedByUserId: String,
    val authorizedByRole: String,
    val createdAtEpochMillis: Long,
)

// Records controlled-stock deltas created by sales, waste, restock, or cancellations.
@Entity(
    tableName = "inventory_movement",
    indices = [Index(value = ["productId"]), Index(value = ["saleId"]), Index(value = ["syncEventId"])],
)
data class InventoryMovementEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val productId: String,
    val quantityDelta: Int,
    val createdAtEpochMillis: Long,
    val movementType: String = "SALE",
    val syncEventId: String? = null,
)

// Stores each blind cash count attempt submitted before a manager approves shift close.
@Entity(tableName = "cash_count_attempt", indices = [Index(value = ["shiftId"])])
data class CashCountAttemptEntity(
    @PrimaryKey val id: String,
    val shiftId: String,
    val cashierId: String,
    val totalCentavos: Long,
    val denominations: String,
    val status: String,
    val note: String?,
    val createdAtEpochMillis: Long,
)

// Stores the immutable approved Corte Z snapshot for a closed shift.
@Entity(tableName = "shift_close", indices = [Index(value = ["shiftId"], unique = true)])
data class ShiftCloseEntity(
    @PrimaryKey val id: String,
    val shiftId: String,
    val expectedCashCentavos: Long,
    val countedCashCentavos: Long,
    val differenceCentavos: Long,
    val approvedByUserId: String,
    val approvedAtEpochMillis: Long,
)
