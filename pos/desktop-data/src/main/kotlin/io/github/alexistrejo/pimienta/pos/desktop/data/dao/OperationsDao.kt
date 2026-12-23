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

    // Same query as Mobile's observeActiveShift(): the UI leaves the register as soon as the shift closes.
    @Query("SELECT * FROM shift WHERE status = 'OPEN' LIMIT 1")
    fun observeActiveShift(): Flow<ShiftEntity?>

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

    @Query("SELECT * FROM sale_line WHERE saleId = :saleId ORDER BY id")
    suspend fun listSaleLines(saleId: String): List<SaleLineEntity>

    @Query("SELECT * FROM payment WHERE saleId = :saleId")
    suspend fun listPayments(saleId: String): List<PaymentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCashWithdrawal(withdrawal: CashWithdrawalEntity)

    @Query("SELECT * FROM cash_withdrawal WHERE shiftId = :shiftId ORDER BY createdAtEpochMillis DESC")
    suspend fun listCashWithdrawals(shiftId: String): List<CashWithdrawalEntity>

    // Print-time lookups: same SQL as Mobile OperationsDao.withdrawal/shiftClose/linesForShift.
    @Query("SELECT * FROM cash_withdrawal WHERE id = :id LIMIT 1")
    suspend fun findCashWithdrawalById(id: String): CashWithdrawalEntity?

    @Query("SELECT * FROM shift_close WHERE id = :id LIMIT 1")
    suspend fun findShiftCloseById(id: String): ShiftCloseEntity?

    @Query("SELECT * FROM sale_line WHERE saleId IN (SELECT id FROM sale WHERE shiftId = :shiftId AND status != 'CANCELLED')")
    suspend fun linesForShift(shiftId: String): List<SaleLineEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInventoryMovements(movements: List<InventoryMovementEntity>)

    @Query("SELECT * FROM inventory_movement WHERE productId = :productId ORDER BY createdAtEpochMillis DESC")
    suspend fun listInventoryMovements(productId: String): List<InventoryMovementEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCashCountAttempt(attempt: CashCountAttemptEntity)

    @Query("SELECT * FROM cash_count_attempt WHERE shiftId = :shiftId ORDER BY createdAtEpochMillis DESC")
    suspend fun listCashCountAttempts(shiftId: String): List<CashCountAttemptEntity>

    @Query("UPDATE cash_count_attempt SET status = :status, note = :note WHERE id = :id")
    suspend fun updateCashCountStatus(id: String, status: String, note: String?)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShiftClose(shiftClose: ShiftCloseEntity)

    @Query("SELECT * FROM shift_close WHERE shiftId = :shiftId LIMIT 1")
    suspend fun findShiftClose(shiftId: String): ShiftCloseEntity?

    // Corte Z aggregates — identical SQL filters to Mobile's OperationsDao.
    @Query("SELECT COALESCE(SUM(grossCentavos), 0) FROM sale WHERE shiftId = :shiftId AND status != 'CANCELLED'")
    suspend fun grossForShift(shiftId: String): Long

    @Query("SELECT COALESCE(SUM(discountCentavos), 0) FROM sale WHERE shiftId = :shiftId AND status != 'CANCELLED'")
    suspend fun discountsForShift(shiftId: String): Long

    @Query("SELECT COALESCE(SUM(totalCentavos), 0) FROM sale WHERE shiftId = :shiftId AND status != 'CANCELLED'")
    suspend fun netForShift(shiftId: String): Long

    @Query("SELECT COUNT(*) FROM sale WHERE shiftId = :shiftId AND status != 'CANCELLED'")
    suspend fun ticketCountForShift(shiftId: String): Int

    @Query("SELECT COUNT(*) FROM sale WHERE shiftId = :shiftId AND status = 'CANCELLED'")
    suspend fun cancelledCountForShift(shiftId: String): Int

    @Query("SELECT COALESCE(SUM(grossCentavos), 0) FROM sale WHERE shiftId = :shiftId AND paymentMethod = 'CORTESIA' AND status != 'CANCELLED'")
    suspend fun courtesyForShift(shiftId: String): Long

    @Query("SELECT COALESCE(SUM(amountCentavos), 0) FROM cash_withdrawal WHERE shiftId = :shiftId")
    suspend fun withdrawalsForShift(shiftId: String): Long

    @Query("SELECT COUNT(*) FROM cash_withdrawal WHERE shiftId = :shiftId")
    suspend fun withdrawalCountForShift(shiftId: String): Int

    @Query("SELECT COALESCE(SUM(totalCentavos), 0) FROM sale WHERE shiftId = :shiftId AND paymentMethod = 'CASH' AND status != 'CANCELLED'")
    suspend fun cashSalesForShift(shiftId: String): Long

    @Query("SELECT COALESCE(SUM(totalCentavos), 0) FROM sale WHERE shiftId = :shiftId AND paymentMethod = 'EXTERNAL_CARD_MP' AND status != 'CANCELLED'")
    suspend fun cardSalesForShift(shiftId: String): Long

    @Query("SELECT COALESCE(SUM(totalCentavos), 0) FROM sale WHERE shiftId = :shiftId AND paymentMethod = 'CASH' AND status = 'CANCELLED'")
    suspend fun cancelledCashForShift(shiftId: String): Long

    @Query("SELECT COALESCE(SUM(subtotalCentavos), 0) FROM sale_line WHERE lineType = :lineType AND saleId IN (SELECT id FROM sale WHERE shiftId = :shiftId AND status != 'CANCELLED')")
    suspend fun lineAmountForShift(shiftId: String, lineType: String): Long

    @Query("SELECT COALESCE(SUM(quantity), 0) FROM sale_line WHERE lineType = :lineType AND saleId IN (SELECT id FROM sale WHERE shiftId = :shiftId AND status != 'CANCELLED')")
    suspend fun lineQuantityForShift(shiftId: String, lineType: String): Int

    // Manager dashboard day window — same SQL as Mobile OperationsDao.
    @Query("SELECT * FROM sale WHERE confirmedAtEpochMillis BETWEEN :from AND :to ORDER BY confirmedAtEpochMillis DESC")
    suspend fun salesBetween(from: Long, to: Long): List<SaleEntity>

    @Query("SELECT * FROM sale_line WHERE saleId IN (SELECT id FROM sale WHERE confirmedAtEpochMillis BETWEEN :from AND :to AND status != 'CANCELLED') ORDER BY subtotalCentavos DESC")
    suspend fun linesBetween(from: Long, to: Long): List<SaleLineEntity>

    @Query("SELECT * FROM cash_withdrawal WHERE createdAtEpochMillis BETWEEN :from AND :to ORDER BY createdAtEpochMillis DESC")
    suspend fun withdrawalsBetween(from: Long, to: Long): List<CashWithdrawalEntity>

    @Query("SELECT * FROM inventory_movement WHERE createdAtEpochMillis BETWEEN :from AND :to ORDER BY createdAtEpochMillis DESC")
    suspend fun inventoryMovementsBetween(from: Long, to: Long): List<InventoryMovementEntity>
}
