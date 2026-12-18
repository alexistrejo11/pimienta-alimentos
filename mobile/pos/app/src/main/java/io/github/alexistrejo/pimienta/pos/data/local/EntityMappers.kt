package io.github.alexistrejo.pimienta.pos.data.local

import io.github.alexistrejo.pimienta.pos.data.local.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ShiftEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SyncStateEntity
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.CashWithdrawal
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.PosPolicy
import io.github.alexistrejo.pimienta.pos.domain.PrintJobSummary
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.SaleLine
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.SyncStatus

// Maps Room entities to persistence-free domain DTOs from :pos-domain.

fun LocalUserEntity.toDomain(): LocalUser = LocalUser(
    id = id,
    displayName = displayName,
    role = role,
    pinHash = pinHash,
    active = active,
)

fun ProductEntity.toDomain(): Product = Product(
    id = id,
    sku = sku,
    barcode = barcode,
    name = name,
    saleCategory = saleCategory,
    unit = unit,
    price = price,
    cost = cost,
    available = available,
    stock = stock,
    stockMin = stockMin,
    stockPolicy = stockPolicy,
    negativeStockLimit = negativeStockLimit,
    centralStock = centralStock,
)

fun ShiftEntity.toDomain(): Shift = Shift(
    id = id,
    deviceId = deviceId,
    siteId = siteId,
    cashierId = cashierId,
    openingCashCentavos = openingCashCentavos,
    openedAtEpochMillis = openedAtEpochMillis,
    status = status,
    nextFolioNumber = nextFolioNumber,
)

fun SaleEntity.toDomain(): Sale = Sale(
    id = id,
    folio = folio,
    shiftId = shiftId,
    cashierId = cashierId,
    grossCentavos = grossCentavos,
    discountCentavos = discountCentavos,
    totalCentavos = totalCentavos,
    paymentMethod = paymentMethod,
    tenderedCentavos = tenderedCentavos,
    changeCentavos = changeCentavos,
    confirmedAtEpochMillis = confirmedAtEpochMillis,
    status = status,
)

fun SaleLineEntity.toDomain(): SaleLine = SaleLine(
    id = id,
    saleId = saleId,
    productId = productId,
    productName = productName,
    categoryName = categoryName,
    quantity = quantity,
    unitPriceCentavos = unitPriceCentavos,
    subtotalCentavos = subtotalCentavos,
    stockPolicy = stockPolicy,
    lineType = lineType,
    sourceBarcode = sourceBarcode,
    authorizedByOperatorId = authorizedByOperatorId,
    authorizedAtEpochMillis = authorizedAtEpochMillis,
    unitCostCentavos = unitCostCentavos,
)

fun CashCountAttemptEntity.toDomain(): CashCountAttempt = CashCountAttempt(
    id = id,
    shiftId = shiftId,
    cashierId = cashierId,
    totalCentavos = totalCentavos,
    denominations = denominations,
    status = status,
    note = note,
    createdAtEpochMillis = createdAtEpochMillis,
)

fun CashWithdrawalEntity.toDomain(): CashWithdrawal = CashWithdrawal(
    id = id,
    folio = folio,
    shiftId = shiftId,
    cashierId = cashierId,
    amountCentavos = amountCentavos,
    reason = reason,
    authorizedByUserId = authorizedByUserId,
    authorizedByRole = authorizedByRole,
    createdAtEpochMillis = createdAtEpochMillis,
)

fun DeviceEntity.toDomain(): DeviceInfo = DeviceInfo(
    id = id,
    name = name,
    visibleCode = visibleCode,
    nextEventSequence = nextEventSequence,
    siteId = siteId,
    status = status,
    minAppVersion = minAppVersion,
    schemaVersionsJson = schemaVersionsJson,
)

fun PrintJobEntity.toDomain(): PrintJobSummary = PrintJobSummary(
    id = id,
    saleId = saleId,
    status = status,
    duplicate = duplicate,
    createdAtEpochMillis = createdAtEpochMillis,
    documentType = documentType,
    templateVersion = templateVersion,
    attemptCount = attemptCount,
    lastAttemptAtEpochMillis = lastAttemptAtEpochMillis,
    lastError = lastError,
)

fun PosPolicyEntity.toDomain(): PosPolicy = PosPolicy(
    siteId = siteId,
    allowNegativeStock = allowNegativeStock,
    allowOpenProducts = allowOpenProducts,
    defaultNegativeStockLimit = defaultNegativeStockLimit,
    staleCatalogWarnHours = staleCatalogWarnHours,
    staleCatalogBlockHours = staleCatalogBlockHours,
    openAmountCategoriesJson = openAmountCategoriesJson,
    stockless = stockless,
    highSaleWarningCentavos = highSaleWarningCentavos,
    highChangeWarningCentavos = highChangeWarningCentavos,
)

fun SyncStateEntity.toDomain(): SyncStatus = SyncStatus(
    baseUrl = baseUrl,
    changesCursor = changesCursor,
    bootstrapSnapshotId = bootstrapSnapshotId,
    lastSuccessfulAtEpochMillis = lastSuccessfulAtEpochMillis,
    lastError = lastError,
    status = status,
)
