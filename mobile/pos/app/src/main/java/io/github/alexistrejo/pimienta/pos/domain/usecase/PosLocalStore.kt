package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.PosDatabase
import io.github.alexistrejo.pimienta.pos.data.local.PosDatabaseProvider
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.dao.OperationsDao
import io.github.alexistrejo.pimienta.pos.data.local.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.domain.SaleLineType
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseCalculator
import java.util.UUID
import kotlinx.serialization.json.Json

// Room access shared by the use cases of one runtime mode: cached policy, outbox envelopes and print jobs.
// Moves to :pos-data together with Room; use cases only see it through their constructors.
internal class PosLocalStore(
    private val provider: PosDatabaseProvider,
    val mode: RuntimeMode,
) {
    val database: PosDatabase get() = provider.database(mode)

    // Reads the locally cached open-amount policy without contacting the server.
    fun openAmountCategories(): List<String> = database.syncProjectionDao().policy()?.let {
        runCatching { Json.decodeFromString<List<String>>(it.openAmountCategoriesJson) }.getOrDefault(emptyList())
    } ?: emptyList()

    fun allowOpenProducts(): Boolean = database.syncProjectionDao().policy()?.allowOpenProducts == true

    // HQ flag: sales must not write local inventory movements.
    fun stockless(): Boolean = database.syncProjectionDao().policy()?.stockless == true

    // Builds the Corte Z snapshot used by Manager UI, print, and the sealed close row.
    fun shiftCloseBreakdown(shiftId: String, openingCashCentavos: Long): ShiftCloseBreakdown {
        val dao = database.operationsDao()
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

    // Persists one outbox row with envelope metadata and advances the device sequence.
    fun enqueueOutbox(
        operations: OperationsDao,
        device: DeviceEntity,
        siteId: String,
        shiftId: String,
        type: String,
        aggregateId: String,
        payloadJson: String,
        occurredAt: Long,
        eventId: String = UUID.randomUUID().toString(),
    ) {
        operations.insertOutbox(
            OutboxEventEntity(
                eventId, device.nextEventSequence, type, aggregateId, "PENDING", occurredAt,
                schemaVersion = 1, deviceId = device.id, siteId = siteId, shiftId = shiftId,
                occurredAtEpochMillis = occurredAt, payloadJson = payloadJson
            )
        )
        operations.updateSequence(device.id, device.nextEventSequence + 1)
    }

    // New pending print request for a sale, withdrawal, Corte Z or drawer kick.
    fun pendingPrintJob(
        documentId: String,
        documentType: String,
        duplicate: Boolean = false,
        createdAt: Long = System.currentTimeMillis(),
    ): PrintJobEntity = PrintJobEntity(UUID.randomUUID().toString(), documentId, "PENDING", duplicate, createdAt, documentType)
}
