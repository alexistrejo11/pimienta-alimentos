package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.domain.CashCountAttempt
import io.github.alexistrejo.pimienta.pos.domain.DashboardSummary
import io.github.alexistrejo.pimienta.pos.domain.DeviceInfo
import io.github.alexistrejo.pimienta.pos.domain.HighSaleWarning
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import io.github.alexistrejo.pimienta.pos.domain.PosPolicy
import io.github.alexistrejo.pimienta.pos.domain.PrintJobSummary
import io.github.alexistrejo.pimienta.pos.domain.Product
import io.github.alexistrejo.pimienta.pos.domain.Sale
import io.github.alexistrejo.pimienta.pos.domain.Shift
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseBreakdown
import io.github.alexistrejo.pimienta.pos.domain.SyncStatus
import io.github.alexistrejo.pimienta.pos.domain.TopProductSummary
import io.github.alexistrejo.pimienta.pos.domain.UnusualChangeWarning
import io.github.alexistrejo.pimienta.pos.domain.WithdrawalDetail
import io.github.alexistrejo.pimienta.pos.domain.sortedCategoryNames
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Read-only views of one mode's database as domain DTOs, ported from Mobile PosQueries. Screens never receive Room entities.
class DesktopPosQueries(private val database: DesktopPosDatabase) {
    // Catalog, users, policy, sync state and the active shift.
    suspend fun device(): DeviceInfo? = database.userAndDeviceDao().currentDevice()?.toDomain()
    suspend fun syncState(): SyncStatus? = database.syncAndPrintDao().currentSyncState()?.toDomain()
    suspend fun users(): List<LocalUser> = database.userAndDeviceDao().listActiveUsers().map { it.toDomain() }
    suspend fun products(): List<Product> = database.catalogDao().catalogWithStock().map { it.toDomain() }
    suspend fun findProductByCode(code: String): Product? = database.catalogDao().findProductByCode(code.trim())?.toDomain()
    suspend fun activeShift(): Shift? = database.operationsDao().activeShift()?.toDomain()
    suspend fun findShift(id: String): Shift? = database.operationsDao().findShiftById(id)?.toDomain()
    suspend fun pendingEvents(): Int = database.syncAndPrintDao().pendingEventCount()
    suspend fun policy(): PosPolicy? = database.catalogDao().currentPolicy()?.toDomain()

    fun observeProducts(): Flow<List<Product>> = database.catalogDao().observeCatalogWithStock().map { rows -> rows.map { it.toDomain() } }
    fun observeUsers(): Flow<List<LocalUser>> = database.userAndDeviceDao().observeActiveUsers().map { rows -> rows.map { it.toDomain() } }
    fun observePolicy(): Flow<PosPolicy?> = database.catalogDao().observePolicy().map { it?.toDomain() }
    fun observeSyncState(): Flow<SyncStatus?> = database.syncAndPrintDao().observeSyncState().map { it?.toDomain() }
    fun observePendingEvents(): Flow<Int> = database.syncAndPrintDao().observePendingEventCount()
    fun observeActiveShift(): Flow<Shift?> = database.operationsDao().observeActiveShift().map { it?.toDomain() }

    // Effective site thresholds from the cached policy; null when the site disabled the warning.
    suspend fun highSaleWarningCentavos(): Long? = HighSaleWarning.thresholdCentavos(policy())
    suspend fun highChangeWarningCentavos(): Long? = UnusualChangeWarning.thresholdCentavos(policy())

    suspend fun saleCategoryNames(): List<String> {
        val siteId = database.catalogDao().currentSite()?.id ?: return emptyList()
        return sortedCategoryNames(database.catalogDao().activeCategoriesForSite(siteId).map { it.name })
    }

    // Shift history, withdrawals, blind counts, Corte Z and print queue.
    suspend fun salesForShift(shiftId: String): List<Sale> = database.operationsDao().listSalesByShift(shiftId).map { it.toDomain() }
    suspend fun cashCounts(shiftId: String): List<CashCountAttempt> =
        database.operationsDao().listCashCountAttempts(shiftId).map { it.toDomain() }
    suspend fun pendingPrintJobs(): List<PrintJobSummary> = database.syncAndPrintDao().pendingPrintJobs().map { it.toDomain() }
    suspend fun shiftCloseBreakdown(shift: Shift): ShiftCloseBreakdown =
        database.shiftCloseBreakdown(shift.id, shift.openingCashCentavos)

    // Joins each withdrawal with local users and its existing print/outbox rows for the history panel.
    suspend fun withdrawalDetails(shiftId: String): List<WithdrawalDetail> {
        val users = database.userAndDeviceDao()
        val sync = database.syncAndPrintDao()
        return database.operationsDao().listCashWithdrawals(shiftId).map { withdrawal ->
            WithdrawalDetail(
                withdrawal = withdrawal.toDomain(),
                cashier = users.findUserById(withdrawal.cashierId)?.toDomain(),
                authorizer = users.findUserById(withdrawal.authorizedByUserId)?.toDomain(),
                printStatus = sync.latestPrintJobStatus(withdrawal.id, "CASH_WITHDRAWAL"),
                syncStatus = sync.outboxEventStatus(withdrawal.id, "CASH_WITHDRAWAL_RECORDED"),
            )
        }
    }

    // Dashboard day uses the PC zone, the same ZoneId sent as X-Timezone.
    suspend fun dailySummary(now: Long = System.currentTimeMillis()): DashboardSummary {
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val dao = database.operationsDao()
        val sales = dao.salesBetween(from, to)
        val validSales = sales.filter { it.status != "CANCELLED" }
        val net = validSales.sumOf { it.totalCentavos }
        val withdrawals = dao.withdrawalsBetween(from, to)
        val movements = dao.inventoryMovementsBetween(from, to)
        val top = dao.linesBetween(from, to).groupBy { it.productName }.map { (name, lines) ->
            TopProductSummary(name, lines.sumOf { it.quantity }, lines.sumOf { it.subtotalCentavos })
        }.sortedWith(compareByDescending<TopProductSummary> { it.quantity }.thenByDescending { it.amountCentavos }).take(5)
        return DashboardSummary(
            grossCentavos = validSales.sumOf { it.grossCentavos },
            discountsCentavos = validSales.sumOf { it.discountCentavos },
            netCentavos = net,
            ticketCount = validSales.size,
            averageTicketCentavos = Money.averageCentavos(net, validSales.size),
            cashCollectedCentavos = validSales.filter { it.paymentMethod == "CASH" }.sumOf { it.totalCentavos },
            withdrawalsCentavos = withdrawals.sumOf { it.amountCentavos },
            withdrawalCount = withdrawals.size,
            cancelledCount = sales.count { it.status == "CANCELLED" },
            wasteCount = movements.count { it.movementType == "WASTE" },
            pendingEvents = database.syncAndPrintDao().pendingEventCount(),
            topProducts = top,
        )
    }
}
