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
import org.junit.Assert.assertEquals
import org.junit.Test

// Every field uses a non-default value so a swapped or dropped mapping fails the equality check.
class EntityMappersTest {

    @Test
    fun localUser() {
        assertEquals(
            LocalUser("u1", "Laura", "MANAGER", "hash", false),
            LocalUserEntity("u1", "Laura", "MANAGER", "hash", false).toDomain(),
        )
    }

    @Test
    fun product() {
        val entity = ProductEntity(
            id = "p1", sku = "SKU", barcode = "750", name = "Agua", saleCategory = "Bebidas", unit = "PZA",
            price = "12.50", cost = "8.00", available = false, stock = "3", stockMin = "1",
            stockPolicy = "CONTROLLED", negativeStockLimit = 4, centralStock = "9",
        )
        assertEquals(
            Product("p1", "SKU", "750", "Agua", "Bebidas", "PZA", "12.50", "8.00", false, "3", "1", "CONTROLLED", 4, "9"),
            entity.toDomain(),
        )
    }

    @Test
    fun shift() {
        assertEquals(
            Shift("s1", "d1", "site", "c1", 5_000, 11, "OPEN", 7),
            ShiftEntity("s1", "d1", "site", "c1", 5_000, 11, "OPEN", 7).toDomain(),
        )
    }

    @Test
    fun saleAndLine() {
        assertEquals(
            Sale("sale", "T1-0001", "s1", "c1", 4_000, 500, 3_500, "CASH", 5_000, 1_500, 22, "CANCELLED"),
            SaleEntity("sale", "T1-0001", "s1", "c1", 4_000, 500, 3_500, "CASH", 5_000, 1_500, 22, "CANCELLED").toDomain(),
        )
        val line = SaleLineEntity(
            id = "l1", saleId = "sale", productId = "p1", productName = "Agua", categoryName = "Bebidas",
            quantity = 2, unitPriceCentavos = 1_250, subtotalCentavos = 2_500, stockPolicy = "CONTROLLED",
            lineType = "PENDING_CATALOG", sourceBarcode = "750", authorizedByOperatorId = 9,
            authorizedAtEpochMillis = 33, unitCostCentavos = 800,
        )
        assertEquals(
            SaleLine("l1", "sale", "p1", "Agua", "Bebidas", 2, 1_250, 2_500, "CONTROLLED", "PENDING_CATALOG", "750", 9, 33, 800),
            line.toDomain(),
        )
    }

    @Test
    fun cashCountAndWithdrawal() {
        assertEquals(
            CashCountAttempt("a1", "s1", "c1", 9_900, "{\"100\":99}", "MISMATCH", "nota", 44),
            CashCountAttemptEntity("a1", "s1", "c1", 9_900, "{\"100\":99}", "MISMATCH", "nota", 44).toDomain(),
        )
        assertEquals(
            CashWithdrawal("w1", "R1-0001", "s1", "c1", 20_000, "RESGUARDO_EFECTIVO", "m1", "MANAGER", 55),
            CashWithdrawalEntity("w1", "R1-0001", "s1", "c1", 20_000, "RESGUARDO_EFECTIVO", "m1", "MANAGER", 55).toDomain(),
        )
    }

    @Test
    fun deviceAndPrintJob() {
        assertEquals(
            DeviceInfo("d1", "Caja 1", "ABC", 12, "site", "ACTIVE", "2.0.0", "{}"),
            DeviceEntity("d1", "Caja 1", "ABC", 12, "site", "ACTIVE", "2.0.0", "{}").toDomain(),
        )
        assertEquals(
            PrintJobSummary("j1", "sale", "FAILED", true, 66, "WITHDRAWAL", 3, 2, 77, "paper"),
            PrintJobEntity("j1", "sale", "FAILED", true, 66, "WITHDRAWAL", 3, 2, 77, "paper").toDomain(),
        )
    }

    @Test
    fun policyAndSyncState() {
        val policy = PosPolicyEntity(
            siteId = "site", allowNegativeStock = true, allowOpenProducts = true, defaultNegativeStockLimit = 5,
            staleCatalogWarnHours = 12, staleCatalogBlockHours = 48, openAmountCategoriesJson = "[\"Bebidas\"]",
            stockless = true, highSaleWarningCentavos = 300_000, highChangeWarningCentavos = 40_000,
        )
        assertEquals(
            PosPolicy("site", true, true, 5, 12, 48, "[\"Bebidas\"]", true, 300_000, 40_000),
            policy.toDomain(),
        )
        assertEquals(
            SyncStatus("https://api", "cursor", "snap", 88, "boom", "ERROR"),
            SyncStateEntity(baseUrl = "https://api", changesCursor = "cursor", bootstrapSnapshotId = "snap",
                lastSuccessfulAtEpochMillis = 88, lastError = "boom", status = "ERROR").toDomain(),
        )
    }
}
