package io.github.alexistrejo.pimienta.pos.desktop.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Stores a cash shift; business rules enforce at most one open shift per device.
@Entity(tableName = "shift", indices = [Index(value = ["deviceId", "status"])])
data class ShiftEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val siteId: String,
    val cashierId: String,
    val openingCashCentavos: Long,
    val openedAtEpochMillis: Long,
    val status: String,
    val nextFolioNumber: Long,
)

// Stores a confirmed sale as an immutable local fact.
@Entity(tableName = "sale", indices = [Index(value = ["folio"], unique = true), Index(value = ["shiftId"])])
data class SaleEntity(
    @PrimaryKey val id: String,
    val folio: String,
    val shiftId: String,
    val cashierId: String,
    val grossCentavos: Long,
    val discountCentavos: Long,
    val totalCentavos: Long,
    val paymentMethod: String,
    val tenderedCentavos: Long,
    val changeCentavos: Long,
    val confirmedAtEpochMillis: Long,
    val status: String = "CONFIRMED",
)

// Stores a line item snapshot exactly as sold.
@Entity(tableName = "sale_line", indices = [Index(value = ["saleId"])])
data class SaleLineEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val productId: String?,
    val productName: String,
    val categoryName: String,
    val quantity: Int,
    val unitPriceCentavos: Long,
    val subtotalCentavos: Long,
    val stockPolicy: String,
    val lineType: String = "CATALOG",
    val sourceBarcode: String? = null,
    val authorizedByOperatorId: Long? = null,
    val authorizedAtEpochMillis: Long? = null,
    val unitCostCentavos: Long? = null,
)

// Stores the payment method and applied amount for a sale.
@Entity(tableName = "payment", indices = [Index(value = ["saleId"])])
data class PaymentEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val method: String,
    val amountCentavos: Long,
)

// Stores an authorized discount attached to a confirmed sale.
@Entity(tableName = "sale_discount", indices = [Index(value = ["saleId"])])
data class SaleDiscountEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val amountCentavos: Long,
    val reason: String,
    val authorizedByUserId: String,
    val authorizedByRole: String,
    val authorizedAtEpochMillis: Long,
    val mode: String? = null,
)

// Stores a permitted post-sale cash cancellation without deleting the original sale.
@Entity(tableName = "sale_cancellation", indices = [Index(value = ["saleId"]), Index(value = ["shiftId"])])
data class SaleCancellationEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val shiftId: String,
    val reason: String,
    val authorizedByUserId: String,
    val authorizedByRole: String,
    val createdAtEpochMillis: Long,
)
