package io.github.alexistrejo.pimienta.pos.domain.usecase

import io.github.alexistrejo.pimienta.pos.data.local.toDomain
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

// Read-only views of the local database as domain DTOs. Screens never receive Room entities.
internal class PosQueries(private val store: PosLocalStore) {
    private val database get() = store.database

    // Catalog, users, policy, sync state and the active shift.
    fun device(): DeviceInfo? = database.operationsDao().device()?.toDomain()
    fun syncState(): SyncStatus? = database.syncDao().state()?.toDomain()
    fun users(): List<LocalUser> = database.userDao().activeUsers().map { it.toDomain() }
    fun products(): List<Product> = database.productDao().getAll().map { it.toDomain() }
    fun findProductByCode(code: String): Product? = database.productDao().findByCode(code.trim())?.toDomain()
    fun activeShift(): Shift? = database.operationsDao().activeShift()?.toDomain()
    fun findShift(id: String): Shift? = database.operationsDao().findShift(id)?.toDomain()
    fun pendingEvents(): Int = database.operationsDao().pendingEventCount()
    fun policy(): PosPolicy? = database.syncProjectionDao().policy()?.toDomain()

    fun observeProducts(): Flow<List<Product>> = database.productDao().observeAll().map { rows -> rows.map { it.toDomain() } }
    fun observeUsers(): Flow<List<LocalUser>> = database.userDao().observeActiveUsers().map { rows -> rows.map { it.toDomain() } }
    fun observePolicy(): Flow<PosPolicy?> = database.syncProjectionDao().observePolicy().map { it?.toDomain() }
    fun observeSyncState(): Flow<SyncStatus?> = database.syncDao().observeState().map { it?.toDomain() }
    fun observePendingEvents(): Flow<Int> = database.operationsDao().observePendingEventCount()
    fun observeActiveShift(): Flow<Shift?> = database.operationsDao().observeActiveShift().map { it?.toDomain() }

    // Effective site thresholds from the cached policy; null when the site disabled the warning.
    fun highSaleWarningCentavos(): Long? = HighSaleWarning.thresholdCentavos(policy())
    fun highChangeWarningCentavos(): Long? = UnusualChangeWarning.thresholdCentavos(policy())

    fun saleCategoryNames(): List<String> {
        val siteId = database.siteDao().current()?.id ?: return emptyList()
        return sortedCategoryNames(database.syncProjectionDao().activeCategories(siteId).map { it.name })
    }

    // Shift history, withdrawals, blind counts, Corte Z and print queue.
    fun salesForShift(shiftId: String): List<Sale> = database.operationsDao().salesForShift(shiftId).map { it.toDomain() }
    fun cashCounts(shiftId: String): List<CashCountAttempt> = database.operationsDao().cashCounts(shiftId).map { it.toDomain() }
    fun pendingPrintJobs(): List<PrintJobSummary> = database.operationsDao().pendingPrintJobs().map { it.toDomain() }
    fun shiftCloseBreakdown(shift: Shift): ShiftCloseBreakdown = store.shiftCloseBreakdown(shift.id, shift.openingCashCentavos)

    // Joins each withdrawal with local users and its existing print/outbox rows for the history panel.
    fun withdrawalDetails(shiftId: String): List<WithdrawalDetail> {
        val dao = database.operationsDao()
        return dao.withdrawals(shiftId).map { withdrawal ->
            WithdrawalDetail(
                withdrawal = withdrawal.toDomain(),
                cashier = dao.findUser(withdrawal.cashierId)?.toDomain(),
                authorizer = dao.findUser(withdrawal.authorizedByUserId)?.toDomain(),
                printStatus = dao.latestPrintJobStatus(withdrawal.id, "CASH_WITHDRAWAL"),
                syncStatus = dao.outboxEventStatus(withdrawal.id, "CASH_WITHDRAWAL_RECORDED"),
            )
        }
    }

    // Dashboard day uses the device zone, the same ZoneId sent as X-Timezone.
    fun dailySummary(now: Long = System.currentTimeMillis()): DashboardSummary {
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
            pendingEvents = dao.pendingEventCount(),
            topProducts = top,
        )
    }
}
