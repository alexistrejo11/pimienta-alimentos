package io.github.alexistrejo.pimienta.pos.desktop.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PaymentEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleCancellationEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleDiscountEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftCloseEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftEntity
import kotlinx.coroutines.flow.Flow

// Manages shifts, sales, payments, discounts, cancellations, withdrawals, inventory, and Corte Z.
@Dao
interface OperationsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShift(shift: ShiftEntity)

    // Same query as Mobile's activeShift(): the database allows a single open shift regardless of device.
    @Query("SELECT * FROM shift WHERE status = 'OPEN' LIMIT 1")
    suspend fun activeShift(): ShiftEntity?

    @Query("SELECT * FROM shift WHERE deviceId = :deviceId AND status = 'OPEN' LIMIT 1")
    suspend fun openShift(deviceId: String): ShiftEntity?

    @Query("SELECT * FROM shift WHERE deviceId = :deviceId AND status = 'OPEN' LIMIT 1")
    fun observeOpenShift(deviceId: String): Flow<ShiftEntity?>

    @Query("SELECT * FROM shift WHERE id = :shiftId LIMIT 1")
    suspend fun findShiftById(shiftId: String): ShiftEntity?

    @Query("SELECT COUNT(*) FROM shift")
    suspend fun countShifts(): Int

    @Query("UPDATE shift SET nextFolioNumber = :nextFolioNumber WHERE id = :shiftId")
    suspend fun updateShiftNextFolio(shiftId: String, nextFolioNumber: Long)

    @Query("UPDATE shift SET status = :status WHERE id = :shiftId")
    suspend fun updateShiftStatus(shiftId: String, status: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSale(sale: SaleEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSaleLines(lines: List<SaleLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: PaymentEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSaleDiscount(discount: SaleDiscountEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSaleCancellation(cancellation: SaleCancellationEntity)

    @Query("UPDATE sale SET status = :status WHERE id = :saleId")
    suspend fun updateSaleStatus(saleId: String, status: String)

    @Query("SELECT * FROM sale WHERE id = :saleId LIMIT 1")
    suspend fun findSaleById(saleId: String): SaleEntity?

    @Query("SELECT * FROM sale WHERE shiftId = :shiftId ORDER BY confirmedAtEpochMillis DESC")
    suspend fun listSalesByShift(shiftId: String): List<SaleEntity>

    @Query("SELECT * FROM sale WHERE shiftId = :shiftId ORDER BY confirmedAtEpochMillis DESC")
    fun observeSalesByShift(shiftId: String): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sale_line WHERE saleId = :saleId")
    suspend fun listSaleLines(saleId: String): List<SaleLineEntity>

    @Query("SELECT * FROM payment WHERE saleId = :saleId")
    suspend fun listPayments(saleId: String): List<PaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCashWithdrawal(withdrawal: CashWithdrawalEntity)

    @Query("SELECT * FROM cash_withdrawal WHERE shiftId = :shiftId ORDER BY createdAtEpochMillis DESC")
    suspend fun listCashWithdrawals(shiftId: String): List<CashWithdrawalEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInventoryMovements(movements: List<InventoryMovementEntity>)

    @Query("SELECT * FROM inventory_movement WHERE productId = :productId ORDER BY createdAtEpochMillis DESC")
    suspend fun listInventoryMovements(productId: String): List<InventoryMovementEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCashCountAttempt(attempt: CashCountAttemptEntity)

    @Query("SELECT * FROM cash_count_attempt WHERE shiftId = :shiftId ORDER BY createdAtEpochMillis DESC")
    suspend fun listCashCountAttempts(shiftId: String): List<CashCountAttemptEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShiftClose(shiftClose: ShiftCloseEntity)

    @Query("SELECT * FROM shift_close WHERE shiftId = :shiftId LIMIT 1")
    suspend fun findShiftClose(shiftId: String): ShiftCloseEntity?
}
