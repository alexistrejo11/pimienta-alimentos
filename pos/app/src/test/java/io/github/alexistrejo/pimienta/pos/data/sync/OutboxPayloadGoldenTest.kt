package io.github.alexistrejo.pimienta.pos.data.sync

import io.github.alexistrejo.pimienta.pos.data.local.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.PaymentEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleCancellationEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleDiscountEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ShiftCloseEntity
import io.github.alexistrejo.pimienta.pos.data.local.entity.ShiftEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

/**
 * Freezes the exact JSON that Mobile sends today for every outbox event and for the sync envelope.
 *
 * Each case compares the produced string with `src/test/resources/golden/outbox/<name>.json`
 * byte for byte (the file holds the JSON plus one trailing newline). No JSON normalization.
 *
 * The test never writes the golden files. On every run it copies what it produced to
 * `app/build/golden-actual/outbox/<name>.json`. To add or update a golden on purpose:
 * 1. run `./gradlew :app:testDebugUnitTest --tests '*OutboxPayloadGolden*'`;
 * 2. diff `build/golden-actual/outbox/` against `src/test/resources/golden/outbox/`;
 * 3. copy the reviewed file by hand and get the protocol change reviewed.
 * A diff here means the wire protocol changed for the backend and for Desktop.
 */
class OutboxPayloadGoldenTest {

    // Fixed, fictitious identifiers and timestamps shared by the cases.
    private val shiftId = "00000000-0000-4000-8000-00000000a001"
    private val saleId = "00000000-0000-4000-8000-00000000b001"
    private val openedAt = 1_766_340_000_000L
    private val confirmedAt = 1_766_343_600_123L

    private val agua = ProductEntity(
        id = "prod-agua-600", sku = "AGUA600", barcode = "7501000000017", name = "Agua natural 600 ml",
        saleCategory = "Bebidas", unit = "PIECE", price = "15.00", cost = "8.00", available = true,
        stock = "24", stockMin = "6", stockPolicy = "CONTROLLED", negativeStockLimit = 0,
    )
    private val sandwich = ProductEntity(
        id = "prod-sandwich", sku = "SAND01", barcode = null, name = "Sándwich de jamón",
        saleCategory = "Comida", unit = "PIECE", price = "35.00", cost = "0", available = false,
        stock = "0", stockMin = "0", stockPolicy = "NOT_CONTROLLED", negativeStockLimit = null,
    )
    private val fruta = ProductEntity(
        id = "prod-fruta-kg", sku = "FRUTA-KG", barcode = "", name = "Fruta picada",
        saleCategory = "Snacks", unit = "KG", price = "60.00", cost = "25.00", available = true,
        stock = "3", stockMin = "1", stockPolicy = "NOT_CONTROLLED", negativeStockLimit = null,
    )

    // --- SHIFT_OPENED ---

    @Test
    fun shiftOpened() = assertGolden(
        "shift_opened",
        OutboxPayloadBuilder.shiftOpened(
            ShiftEntity(shiftId, "device-fixture-01", "site-fixture-01", "operator-7", 50_000, openedAt, "OPEN", 1),
        ),
    )

    // --- SALE_CONFIRMED variants ---

    // Cash with change; catalog lines with and without cost, product barcode, explicit scan barcode,
    // unavailable product, non-PIECE unit and a product missing from the lookup map.
    @Test
    fun saleConfirmedCashWithChange() {
        val sale = sale(gross = 11_500, discount = 0, total = 11_500, method = "CASH", tendered = 20_000, change = 8_500)
        val lines = listOf(
            line("line-01", "prod-agua-600", "Agua natural 600 ml", "Bebidas", 2, 1_500, "CONTROLLED", unitCost = 800),
            line("line-02", "prod-sandwich", "Sándwich de jamón", "Comida", 1, 3_500, "NOT_CONTROLLED", sourceBarcode = "SAND01"),
            line("line-03", "prod-fruta-kg", "Fruta picada", "Snacks", 1, 3_000, "NOT_CONTROLLED", unitCost = 1_250),
            line("line-04", "prod-retired", "Galleta retirada", "Snacks", 1, 2_000, "NOT_CONTROLLED"),
        )
        assertGolden(
            "sale_confirmed_cash_with_change",
            OutboxPayloadBuilder.saleConfirmed(sale, lines, payment("CASH", 11_500), null, products(agua, sandwich, fruta)),
        )
    }

    @Test
    fun saleConfirmedExternalCard() {
        val sale = sale(gross = 3_000, discount = 0, total = 3_000, method = "EXTERNAL_CARD_MP", tendered = 0, change = 0)
        val lines = listOf(line("line-01", "prod-agua-600", "Agua natural 600 ml", "Bebidas", 2, 1_500, "CONTROLLED", unitCost = 800))
        assertGolden(
            "sale_confirmed_external_card",
            OutboxPayloadBuilder.saleConfirmed(sale, lines, payment("EXTERNAL_CARD_MP", 3_000), null, products(agua)),
        )
    }

    @Test
    fun saleConfirmedWithDiscount() {
        val sale = sale(gross = 7_000, discount = 2_000, total = 5_000, method = "CASH", tendered = 5_000, change = 0)
        val lines = listOf(line("line-01", "prod-sandwich", "Sándwich de jamón", "Comida", 2, 3_500, "NOT_CONTROLLED"))
        val discount = SaleDiscountEntity("disc-01", saleId, 2_000, "Personal docente", "7", "MANAGER", confirmedAt, mode = "TARGET_AMOUNT")
        assertGolden(
            "sale_confirmed_with_discount",
            OutboxPayloadBuilder.saleConfirmed(sale, lines, payment("CASH", 5_000), discount, products(sandwich)),
        )
    }

    // Discount rows written before discount modes existed have mode = null.
    @Test
    fun saleConfirmedDiscountWithoutMode() {
        val sale = sale(gross = 3_000, discount = 500, total = 2_500, method = "CASH", tendered = 3_000, change = 500)
        val lines = listOf(line("line-01", "prod-agua-600", "Agua natural 600 ml", "Bebidas", 2, 1_500, "CONTROLLED", unitCost = 800))
        val discount = SaleDiscountEntity("disc-01", saleId, 500, "Promoción", "7", "MANAGER", confirmedAt)
        assertGolden(
            "sale_confirmed_discount_without_mode",
            OutboxPayloadBuilder.saleConfirmed(sale, lines, payment("CASH", 2_500), discount, products(agua)),
        )
    }

    @Test
    fun saleConfirmedOpenAmount() {
        val sale = sale(gross = 1_250, discount = 0, total = 1_250, method = "CASH", tendered = 1_300, change = 50)
        val lines = listOf(
            line("line-01", null, "Monto Abierto · Bebidas", "Bebidas", 1, 1_250, "NOT_CONTROLLED", lineType = "OPEN_AMOUNT"),
        )
        assertGolden(
            "sale_confirmed_open_amount",
            OutboxPayloadBuilder.saleConfirmed(sale, lines, payment("CASH", 1_250), null, emptyMap()),
        )
    }

    @Test
    fun saleConfirmedPendingCatalog() {
        val sale = sale(gross = 2_200, discount = 0, total = 2_200, method = "CASH", tendered = 2_200, change = 0)
        val lines = listOf(
            line(
                "line-01", null, "Producto pendiente 7509999999999", "Pendiente", 1, 2_200, "NOT_CONTROLLED",
                lineType = "PENDING_CATALOG", sourceBarcode = "7509999999999",
                authorizedByOperatorId = 42, authorizedAt = 1_766_343_590_500L,
            ),
        )
        assertGolden(
            "sale_confirmed_pending_catalog",
            OutboxPayloadBuilder.saleConfirmed(sale, lines, payment("CASH", 2_200), null, emptyMap()),
        )
    }

    // Courtesy: a full-courtesy discount covers the gross, payment method CORTESIA with zero total.
    @Test
    fun saleConfirmedCortesia() {
        val sale = sale(gross = 3_500, discount = 3_500, total = 0, method = "CORTESIA", tendered = 0, change = 0)
        val lines = listOf(line("line-01", "prod-sandwich", "Sándwich de jamón", "Comida", 1, 3_500, "NOT_CONTROLLED"))
        val discount = SaleDiscountEntity("disc-01", saleId, 3_500, "Cortesía dirección", "3", "ADMIN", confirmedAt, mode = "FULL_COURTESY")
        assertGolden(
            "sale_confirmed_cortesia",
            OutboxPayloadBuilder.saleConfirmed(sale, lines, payment("CORTESIA", 0), discount, products(sandwich)),
        )
    }

    // --- Remaining event types ---

    @Test
    fun saleCancelled() = assertGolden(
        "sale_cancelled",
        OutboxPayloadBuilder.saleCancelled(
            sale(gross = 3_000, discount = 0, total = 3_000, method = "CASH", tendered = 5_000, change = 2_000, status = "CANCELLED"),
            SaleCancellationEntity("cancel-01", saleId, shiftId, "Cobro duplicado", "7", "MANAGER", confirmedAt + 60_000),
        ),
    )

    @Test
    fun wasteRecorded() = assertGolden(
        "waste_recorded",
        OutboxPayloadBuilder.wasteRecorded(
            InventoryMovementEntity("mov-waste-01", "", agua.id, -3, confirmedAt, movementType = "WASTE"),
            agua,
            "Envase dañado",
        ),
    )

    @Test
    fun restockRecorded() = assertGolden(
        "restock_recorded",
        OutboxPayloadBuilder.restockRecorded(
            InventoryMovementEntity("mov-restock-01", "", agua.id, 12, confirmedAt, movementType = "RESTOCK"),
            agua,
            "Entrega de almacén",
        ),
    )

    @Test
    fun cashWithdrawalRecorded() = assertGolden(
        "cash_withdrawal_recorded",
        OutboxPayloadBuilder.cashWithdrawalRecorded(
            CashWithdrawalEntity("withdrawal-01", "R1-0001", shiftId, "operator-7", 100_000, "Sangría de caja", "7", "MANAGER", confirmedAt),
        ),
    )

    @Test
    fun cashCountSubmitted() = assertGolden(
        "cash_count_submitted",
        OutboxPayloadBuilder.cashCountSubmitted(
            CashCountAttemptEntity("count-01", shiftId, "operator-7", 61_500, "total=61500", "SUBMITTED", null, confirmedAt),
        ),
    )

    @Test
    fun shiftClosed() = assertGolden(
        "shift_closed",
        OutboxPayloadBuilder.shiftClosed(
            ShiftCloseEntity("close-01", shiftId, 62_000, 61_500, -500, "7", confirmedAt + 120_000),
        ),
    )

    // --- Sync envelope (wire body of POST api/v1/pos/sync/events) ---

    // Row with persisted device/site/shift metadata and a stored payload.
    @Test
    fun envelopeWithStoredMetadata() = assertGolden(
        "envelope_stored_metadata",
        encodeEvents(storedEvent()),
    )

    // Legacy row: no device/site/shift/payload columns, so defaults and the aggregateId fallback apply.
    @Test
    fun envelopeLegacyRowUsesDefaults() = assertGolden(
        "envelope_legacy_row",
        encodeEvents(legacyEvent()),
    )

    @Test
    fun envelopeBatchKeepsOrder() = assertGolden(
        "envelope_batch",
        encodeEvents(storedEvent(), legacyEvent()),
    )

    // --- Helpers ---

    private fun sale(
        gross: Long,
        discount: Long,
        total: Long,
        method: String,
        tendered: Long,
        change: Long,
        status: String = "CONFIRMED",
    ) = SaleEntity(saleId, "T1-0001", shiftId, "operator-7", gross, discount, total, method, tendered, change, confirmedAt, status)

    private fun line(
        id: String,
        productId: String?,
        name: String,
        category: String,
        quantity: Int,
        unitPrice: Long,
        stockPolicy: String,
        lineType: String = "CATALOG",
        sourceBarcode: String? = null,
        authorizedByOperatorId: Long? = null,
        authorizedAt: Long? = null,
        unitCost: Long? = null,
    ) = SaleLineEntity(
        id, saleId, productId, name, category, quantity, unitPrice, unitPrice * quantity, stockPolicy,
        lineType, sourceBarcode, authorizedByOperatorId, authorizedAt, unitCost,
    )

    private fun payment(method: String, amount: Long) = PaymentEntity("payment-01", saleId, method, amount)

    private fun products(vararg items: ProductEntity) = items.associateBy { it.id }

    private fun storedEvent() = OutboxEventEntity(
        id = "00000000-0000-4000-8000-00000000e001",
        sequence = 17,
        type = "SHIFT_OPENED",
        aggregateId = shiftId,
        status = "PENDING",
        createdAtEpochMillis = openedAt,
        schemaVersion = 1,
        deviceId = "device-fixture-01",
        siteId = "site-fixture-01",
        shiftId = shiftId,
        occurredAtEpochMillis = openedAt + 7,
        payloadJson = """{"shiftId":"$shiftId","cashierOperatorId":"operator-7","openingCashCentavos":50000}""",
    )

    private fun legacyEvent() = OutboxEventEntity(
        id = "00000000-0000-4000-8000-00000000e002",
        sequence = 18,
        type = "SALE_CONFIRMED",
        aggregateId = saleId,
        status = "FAILED",
        createdAtEpochMillis = confirmedAt,
    )

    // Encodes rows exactly as PosSyncPipeline sends them through Retrofit.
    private fun encodeEvents(vararg events: OutboxEventEntity): String {
        val json = DeviceApiFactory.json()
        val request = EventsRequest(events.map { it.toEnvelope("device-default", "site-default", json) })
        return json.encodeToString(EventsRequest.serializer(), request)
    }

    // Saves the actual output for manual review, then compares it with the committed golden.
    private fun assertGolden(name: String, actual: String) {
        val produced = "$actual\n"
        File("build/golden-actual/outbox").apply { mkdirs() }.resolve("$name.json").writeText(produced)
        val resource = javaClass.getResource("/golden/outbox/$name.json")
        assertNotNull("Missing golden golden/outbox/$name.json; review build/golden-actual/outbox/$name.json", resource)
        assertEquals("Protocol drift in golden/outbox/$name.json", resource!!.readText(Charsets.UTF_8), produced)
    }
}
