package io.github.alexistrejo.pimienta.pos.desktop.usecase

import io.github.alexistrejo.pimienta.pos.domain.InventoryMovementKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopRecordInventoryMovementTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fixture() = DesktopUseCaseFixture(tempFolder.newFolder().toPath())

    @Test
    fun recordsWasteAndRestockWithExpectedSignAndPayload() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val record = DesktopRecordInventoryMovement(it.runner)

            assertTrue(record(shift, it.agua.toDomain(), 3, InventoryMovementKind.WASTE, "  Envase dañado  "))
            assertTrue(record(shift, it.agua.toDomain(), 12, InventoryMovementKind.RESTOCK, "Entrega"))

            val movements = it.db.operationsDao().listInventoryMovements("prod-agua")
            val waste = movements.single { m -> m.movementType == "WASTE" }
            val restock = movements.single { m -> m.movementType == "RESTOCK" }
            assertEquals(-3, waste.quantityDelta)
            assertEquals(waste.id, waste.saleId)
            assertEquals(12, restock.quantityDelta)
            assertEquals(restock.id, restock.saleId)

            val events = it.db.syncAndPrintDao().listOutboxEvents()
            val wasteEvent = events.single { e -> e.type == "WASTE_RECORDED" }
            val restockEvent = events.single { e -> e.type == "RESTOCK_RECORDED" }
            assertEquals(waste.syncEventId, wasteEvent.id)
            assertEquals(restock.syncEventId, restockEvent.id)
            assertTrue(wasteEvent.payloadJson.orEmpty().contains("\"quantity\":3,\"reason\":\"Envase dañado\""))
            assertTrue(restockEvent.payloadJson.orEmpty().contains("\"quantity\":12,\"reason\":\"Entrega\""))
            assertEquals(4L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }

    @Test
    fun rejectsInvalidInputInactiveShiftOrUnknownProductWithoutWriting() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            val record = DesktopRecordInventoryMovement(it.runner)
            val before = it.rowCounts()

            assertFalse(record(shift, it.agua.toDomain(), 0, InventoryMovementKind.WASTE, "Motivo"))
            assertFalse(record(shift, it.agua.toDomain(), -2, InventoryMovementKind.WASTE, "Motivo"))
            assertFalse(record(shift, it.agua.toDomain(), 2, InventoryMovementKind.WASTE, "   "))
            assertFalse(record(shift, it.agua.toDomain().copy(id = "missing"), 2, InventoryMovementKind.WASTE, "Motivo"))
            assertFalse(record(shift.copy(id = "stale"), it.agua.toDomain(), 2, InventoryMovementKind.WASTE, "Motivo"))
            assertEquals(before, it.rowCounts())
        }
    }

    @Test
    fun failureInOutboxRollsBackMovementAndSequence() = runBlocking {
        fixture().use {
            it.seed()
            val shift = DesktopOpenShift(it.runner)("u-1", 50_000L)!!
            it.abortInsertsInto("outbox_event")
            val before = it.rowCounts()

            try {
                DesktopRecordInventoryMovement(it.runner)(shift, it.agua.toDomain(), 3, InventoryMovementKind.WASTE, "Fallo")
                fail("Expected SQLite abort")
            } catch (e: Exception) {
                assertTrue(e.message.orEmpty().contains("forced"))
            }

            assertEquals(before, it.rowCounts())
            assertEquals(2L, it.db.userAndDeviceDao().currentDevice()?.nextEventSequence)
        }
    }
}
