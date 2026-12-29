package io.github.alexistrejo.pimienta.pos.data.local
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.alexistrejo.pimienta.pos.data.local.entity.SyncStateEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ShiftEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.domain.ShiftCloseCalculator
import io.github.alexistrejo.pimienta.pos.data.sync.ProductDto
import io.github.alexistrejo.pimienta.pos.data.sync.toProductEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import io.github.alexistrejo.pimienta.pos.data.telemetry.PosTelemetryLogger
import org.junit.*
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class PosDatabaseInstrumentedTest {
 private lateinit var db: PosDatabase
 @Before fun setUp(){db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),PosDatabase::class.java).allowMainThreadQueries().build()}
 @After fun tearDown(){db.close()}
 @Test fun syncStatePersistsCursor(){db.syncDao().saveState(SyncStateEntity(baseUrl="https://backend/",changesCursor="c1",status="ONLINE"));Assert.assertEquals("c1",db.syncDao().state()?.changesCursor)}

 @Test fun multipleShiftsCanBeClosedOnSameDeviceWithoutUniqueConstraintFailure() {
  val dao = db.operationsDao()
  val device = DeviceEntity("dev-1", "Tablet 1", "T1", 1)
  dao.insertDevice(device)

  val shift1 = ShiftEntity("shift-1", device.id, "site-1", "user-1", 1000, 1000, "OPEN", 1)
  dao.insertShift(shift1)
  dao.updateShiftStatus(shift1.id, "CLOSED")

  val shift2 = ShiftEntity("shift-2", device.id, "site-1", "user-1", 1000, 2000, "OPEN", 1)
  dao.insertShift(shift2)
  dao.updateShiftStatus(shift2.id, "CLOSED")

  val shift3 = ShiftEntity("shift-3", device.id, "site-1", "user-1", 1000, 3000, "OPEN", 1)
  dao.insertShift(shift3)
  dao.updateShiftStatus(shift3.id, "CLOSED")

  Assert.assertNull(dao.activeShift())
  Assert.assertEquals("CLOSED", dao.findShift("shift-1")?.status)
  Assert.assertEquals("CLOSED", dao.findShift("shift-2")?.status)
  Assert.assertEquals("CLOSED", dao.findShift("shift-3")?.status)
 }

 // Verifies the Phase 3 projections and cursor commit together in one Room transaction.
 @Test fun phase3ProjectionStoresPoliciesCategoriesAndSequenceCursorAtomically(){
  db.runInTransaction {
   db.syncProjectionDao().insertPolicy(PosPolicyEntity(siteId="1",allowNegativeStock=true,allowOpenProducts=true,defaultNegativeStockLimit=5,staleCatalogWarnHours=24,staleCatalogBlockHours=72,openAmountCategoriesJson="[\"Bebidas\"]"))
   db.syncProjectionDao().insertCategories(listOf(CatalogCategoryEntity("1","Bebidas")))
   db.syncDao().saveState(SyncStateEntity(baseUrl="https://backend/",changesCursor="cursor-hq-1-s42",status="ONLINE"))
  }
  Assert.assertTrue(db.syncProjectionDao().policy()!!.allowOpenProducts)
  Assert.assertEquals(listOf("Bebidas"),db.syncProjectionDao().activeCategories("1").map { it.name })
  Assert.assertEquals("cursor-hq-1-s42",db.syncDao().state()?.changesCursor)
 }

  @Test fun telemetryQueueIsBoundedAndReturnsBatches(){
  val logger=PosTelemetryLogger(db)
  repeat(205){logger.record("debug","test-event","event-$it")}
  Assert.assertEquals(200,db.operationsDao().telemetryCount())
  Assert.assertEquals(50,db.operationsDao().pendingTelemetry(50).size)
  Assert.assertTrue(db.operationsDao().pendingTelemetry(200).all { it.traceId == null })
  val traced="550e8400-e29b-41d4-a716-446655440000"
  logger.record("ERROR","traced","with-id", traceId = traced)
  Assert.assertEquals(traced, db.operationsDao().pendingTelemetry(200).single { it.eventType == "traced" }.traceId)
  }

  // Verifies that authorization evidence survives Room persistence for one open line.
  @Test fun openAmountLineStoresAuthorizationEvidenceWithoutInventoryRows(){
   db.operationsDao().insertLines(listOf(SaleLineEntity("line-1", "sale-1", null, "Producto abierto · Bebidas", "Bebidas", 1, 4500, 4500, "NOT_CONTROLLED", "OPEN_AMOUNT", null, 42, 1726358400000)))
   val line = db.operationsDao().linesForSale("sale-1").single()
   Assert.assertEquals(42L, line.authorizedByOperatorId)
   Assert.assertEquals(1726358400000L, line.authorizedAtEpochMillis)
   Assert.assertTrue(db.operationsDao().movementsBetween(0, Long.MAX_VALUE).isEmpty())
  }

  // Verifies a Device API offer response replaces the stored row like persistUpdatedOffer.
  @Test fun offerUpdateDtoReplacesStoredCatalogRow() {
   val original = ProductDto(
    id = "9",
    sku = "INT-1",
    barcode = null,
    name = "Agua",
    saleCategory = "Bebidas",
    unit = "PIECE",
    priceCentavos = 1500,
    costCentavos = 0,
    available = true,
    stockQuantity = 0,
    stockMinQuantity = 0,
    stockPolicy = "NOT_CONTROLLED",
   )
   db.productDao().insertAll(listOf(original.toProductEntity()))
   val product = original.copy(priceCentavos = 1800, saleCategory = "Snacks", stockPolicy = "CONTROLLED").toProductEntity()
   db.runInTransaction {
    db.productDao().insertAll(listOf(product))
    db.syncProjectionDao().insertCategories(listOf(CatalogCategoryEntity("1", product.saleCategory)))
   }
   val stored = db.productDao().getAll().single()
   Assert.assertEquals("Agua", stored.name)
   Assert.assertEquals("18.00", stored.price)
   Assert.assertEquals("Snacks", stored.saleCategory)
   Assert.assertEquals("CONTROLLED", stored.stockPolicy)
   Assert.assertEquals(listOf("Snacks"), db.syncProjectionDao().activeCategories("1").map { it.name })
  }

  // Verifies that catalog changes emit immediately to the Compose-facing Room flow.
  @Test fun productFlowEmitsRemoteCatalogChanges() = runBlocking {
   Assert.assertTrue(db.productDao().observeAll().first().isEmpty())
   db.productDao().insertAll(listOf(ProductEntity("p1", "SKU-1", null, "Agua", "Bebidas", "PIECE", "10.00", "5.00", true, "10", "0", "UNLIMITED", null)))
   Assert.assertEquals("Agua", db.productDao().observeAll().first().single().name)
  }

  // Verifies that unsynced local deductions remain visible over a newer central snapshot.
  @Test fun pendingStockDeltaIsKeptSeparateFromCentralSnapshot(){
   db.productDao().insertAll(listOf(ProductEntity("p1", "SKU-1", null, "Agua", "Bebidas", "PIECE", "10.00", "5.00", true, "10", "0", "CONTROLLED", null, "10")))
   db.operationsDao().insertOutbox(OutboxEventEntity("event-1", 1, "SALE_CONFIRMED", "sale-1", "PENDING", 1))
   db.operationsDao().insertMovements(listOf(InventoryMovementEntity("movement-1", "sale-1", "p1", -2, 1, syncEventId="event-1")))
   Assert.assertEquals(8, db.productDao().getAll().single().stock.toBigDecimal().toInt())
   Assert.assertEquals("10", db.productDao().getAll().single().centralStock)
   db.syncDao().markRejected("event-1", "invalid device")
   Assert.assertEquals(10, db.productDao().getAll().single().stock.toBigDecimal().toInt())
  }

  // Verifies that a pending cancellation reverses only its own sale movement.
  @Test fun cancellationUsesItsOwnOutboxEvent(){
   db.productDao().insertAll(listOf(ProductEntity("p1", "SKU-1", null, "Agua", "Bebidas", "PIECE", "10.00", "5.00", true, "8", "0", "CONTROLLED", null, "8")))
   db.operationsDao().insertOutbox(OutboxEventEntity("sale-event", 1, "SALE_CONFIRMED", "sale-1", "SYNCED", 1))
   db.operationsDao().insertOutbox(OutboxEventEntity("cancel-event", 2, "SALE_CANCELLED", "sale-1", "PENDING", 2))
   db.operationsDao().insertMovements(listOf(
    InventoryMovementEntity("sale-movement", "sale-1", "p1", -2, 1, syncEventId="sale-event"),
    InventoryMovementEntity("cancel-movement", "sale-1", "p1", 2, 2, "SALE_CANCELLATION", "cancel-event"),
   ))
   Assert.assertEquals(10, db.productDao().getAll().single().stock.toBigDecimal().toInt())
  }

  // Verifies that operational movements do not alter products whose stock is not controlled.
  @Test fun pendingMovementDoesNotAlterUnlimitedStock(){
   db.productDao().insertAll(listOf(ProductEntity("p1", "SKU-1", null, "Agua", "Bebidas", "PIECE", "10.00", "5.00", true, "10", "0", "UNLIMITED", null, "10")))
   db.operationsDao().insertOutbox(OutboxEventEntity("event-1", 1, "RESTOCK_RECORDED", "movement-1", "PENDING", 1))
   db.operationsDao().insertMovements(listOf(InventoryMovementEntity("movement-1", "movement-1", "p1", 5, 1, "RESTOCK", "event-1")))
   Assert.assertEquals(10, db.productDao().getAll().single().stock.toBigDecimal().toInt())
  }

  // Corte Z: cash + open/pending lines enter the drawer; card, courtesy and cancelled cash do not.
  @Test fun shiftCloseQueriesIncludeOpenPendingAndExcludeCourtesyCardAndCancelledCash() {
   val dao = db.operationsDao()
   val shiftId = "shift-1"
   fun sale(id: String, folio: String, gross: Long, discount: Long, total: Long, method: String, status: String = "CONFIRMED") =
    SaleEntity(id, folio, shiftId, "cashier", gross, discount, total, method, total, 0, 1, status)
   dao.insertSale(sale("s-catalog", "F1", 10_000, 1_000, 9_000, "CASH"))
   dao.insertSale(sale("s-open", "F2", 4_500, 0, 4_500, "CASH"))
   dao.insertSale(sale("s-pending", "F3", 2_000, 0, 2_000, "CASH"))
   dao.insertSale(sale("s-card", "F4", 3_000, 0, 3_000, "EXTERNAL_CARD_MP"))
   dao.insertSale(sale("s-courtesy", "F5", 8_000, 8_000, 0, "CORTESIA"))
   dao.insertSale(sale("s-cancelled", "F6", 5_000, 0, 5_000, "CASH", "CANCELLED"))
   dao.insertLines(listOf(
    SaleLineEntity("l1", "s-catalog", "p1", "Agua", "Bebidas", 1, 10_000, 10_000, "NOT_CONTROLLED", "CATALOG"),
    SaleLineEntity("l2", "s-open", null, "Producto abierto · Snack", "Snack", 1, 4_500, 4_500, "NOT_CONTROLLED", "OPEN_AMOUNT"),
    SaleLineEntity("l3", "s-pending", null, "Producto pendiente de catálogo · 999", "Pendiente de catálogo", 1, 2_000, 2_000, "UNLIMITED", "PENDING_CATALOG"),
    SaleLineEntity("l4", "s-card", "p2", "Jugo", "Bebidas", 1, 3_000, 3_000, "NOT_CONTROLLED", "CATALOG"),
    SaleLineEntity("l5", "s-courtesy", "p3", "Galleta", "Snack", 1, 8_000, 8_000, "NOT_CONTROLLED", "CATALOG"),
    SaleLineEntity("l6", "s-cancelled", "p1", "Agua", "Bebidas", 1, 5_000, 5_000, "NOT_CONTROLLED", "CATALOG"),
   ))
   dao.insertWithdrawal(CashWithdrawalEntity("w1", "SG-1", shiftId, "cashier", 10_000, "RESGUARDO_EFECTIVO", "manager", "MANAGER", 1))

   Assert.assertEquals(15_500L, dao.cashSalesForShift(shiftId))
   Assert.assertEquals(3_000L, dao.cardSalesForShift(shiftId))
   Assert.assertEquals(8_000L, dao.courtesyForShift(shiftId))
   Assert.assertEquals(5_000L, dao.cancelledCashForShift(shiftId))
   Assert.assertEquals(4_500L, dao.lineAmountForShift(shiftId, "OPEN_AMOUNT"))
   Assert.assertEquals(2_000L, dao.lineAmountForShift(shiftId, "PENDING_CATALOG"))
   Assert.assertEquals(21_000L, dao.lineAmountForShift(shiftId, "CATALOG"))
   Assert.assertEquals(27_500L, dao.grossForShift(shiftId))
   Assert.assertEquals(9_000L, dao.discountsForShift(shiftId))
   Assert.assertEquals(18_500L, dao.netForShift(shiftId))
   val close = ShiftCloseCalculator.breakdown(
    openingCashCentavos = 50_000,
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
    catalogCentavos = dao.lineAmountForShift(shiftId, "CATALOG"),
    openAmountCentavos = dao.lineAmountForShift(shiftId, "OPEN_AMOUNT"),
    openAmountQuantity = dao.lineQuantityForShift(shiftId, "OPEN_AMOUNT"),
    pendingCatalogCentavos = dao.lineAmountForShift(shiftId, "PENDING_CATALOG"),
    pendingCatalogQuantity = dao.lineQuantityForShift(shiftId, "PENDING_CATALOG"),
   )
   Assert.assertEquals(55_500L, close.expectedCashCentavos)
   Assert.assertTrue(close.commercialMixIsConsistent())
   Assert.assertTrue(close.lineMixIsConsistent())
  }
 }
