package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.domain.SaleLineType
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseCalculator
import kotlinx.serialization.json.Json

// Desktop counterpart of Mobile's PosLocalStore helpers. Every function runs on the database passed as
// receiver, which inside DesktopTransactionRunner.write is the runner's own database.

// Reads the locally cached open-amount categories; malformed JSON means none, as on Mobile.
internal fun PosPolicyEntity?.openAmountCategories(): List<String> = this?.let {
    runCatching { Json.decodeFromString<List<String>>(it.openAmountCategoriesJson) }.getOrDefault(emptyList())
} ?: emptyList()

internal fun PosPolicyEntity?.allowOpenProducts(): Boolean = this?.allowOpenProducts == true

// HQ flag: sales must not write local inventory movements.
internal fun PosPolicyEntity?.stockless(): Boolean = this?.stockless == true

// Builds the Corte Z snapshot used by Manager UI, print, and the sealed close row (same as Mobile's PosLocalStore).
internal suspend fun DesktopPosDatabase.shiftCloseBreakdown(
    shiftId: String,
    openingCashCentavos: Long,
): ShiftCloseBreakdown {
    val dao = operationsDao()
    return ShiftCloseCalculator.breakdown(
        openingCashCentavos = openingCashCentavos,
        cashSalesCentavos = dao.cashSalesForShift(shiftId),
        cardSalesCentavos = dao.cardSalesForShift(shiftId),
        courtesyGrossCentavos = dao.courtesyForShift(shiftId),
        discountsCentavos = dao.discountsForShift(shiftId),
        grossCentavos = dao.grossForShift(shiftId),
        netCentavos = dao.netForShift(shiftId),
        withdrawalsCentavos = dao.withdrawalsForShift(shiftId),
        withdrawalCount = dao.withdrawalCountForShift(shiftId),
        cancelledCount = dao.cancelledCountForShift(shiftId),
        cancelledCashCentavos = dao.cancelledCashForShift(shiftId),
        ticketCount = dao.ticketCountForShift(shiftId),
        catalogCentavos = dao.lineAmountForShift(shiftId, SaleLineType.CATALOG.name),
        openAmountCentavos = dao.lineAmountForShift(shiftId, SaleLineType.OPEN_AMOUNT.name),
        openAmountQuantity = dao.lineQuantityForShift(shiftId, SaleLineType.OPEN_AMOUNT.name),
        pendingCatalogCentavos = dao.lineAmountForShift(shiftId, SaleLineType.PENDING_CATALOG.name),
        pendingCatalogQuantity = dao.lineQuantityForShift(shiftId, SaleLineType.PENDING_CATALOG.name),
    )
}

// Persists one outbox row with envelope metadata and advances the device sequence in the same transaction.
internal suspend fun DesktopPosDatabase.enqueueOutbox(
    device: DeviceEntity,
    siteId: String,
    shiftId: String,
    type: String,
    aggregateId: String,
    payloadJson: String,
    occurredAt: Long,
    eventId: String,
) {
    syncAndPrintDao().insertOutboxEvent(
        OutboxEventEntity(
            eventId, device.nextEventSequence, type, aggregateId, "PENDING", occurredAt,
            schemaVersion = 1, deviceId = device.id, siteId = siteId, shiftId = shiftId,
            occurredAtEpochMillis = occurredAt, payloadJson = payloadJson,
        )
    )
    userAndDeviceDao().updateNextEventSequence(device.id, device.nextEventSequence + 1)
}

// New pending print request for a sale, withdrawal, Corte Z, drawer kick or reprint; X5 delivers it after commit.
internal fun pendingPrintJob(
    id: String,
    documentId: String,
    documentType: String,
    createdAt: Long,
    duplicate: Boolean = false,
): PrintJobEntity = PrintJobEntity(id, documentId, "PENDING", duplicate, createdAt, documentType)
