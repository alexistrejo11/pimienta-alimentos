package io.github.alexistrejo.pimienta.pos.desktop.usecase

import androidx.room.execSQL
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import io.github.alexistrejo.pimienta.pos.data.local.LocalSettings
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeModeStore
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDataPaths
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopDatabaseProvider
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase
import io.github.alexistrejo.pimienta.pos.desktop.data.DesktopTransactionRunner
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.domain.CartLine
import io.github.alexistrejo.pimienta.pos.domain.LocalUser
import io.github.alexistrejo.pimienta.pos.domain.Money
import java.nio.file.Path

// In-memory device-local settings; only the kitchen ticket filter matters for sale confirmation.
internal class FakeLocalSettings(var kitchenFilter: Boolean = false) : LocalSettings {
    override fun kitchenTicketPrintFilterEnabled() = kitchenFilter
    override fun setKitchenTicketPrintFilterEnabled(enabled: Boolean) {
        kitchenFilter = enabled
    }
    override fun salesCardNamesUppercase() = false
    override fun setSalesCardNamesUppercase(enabled: Boolean) = Unit
    override fun salesCardShowSku() = false
    override fun setSalesCardShowSku(enabled: Boolean) = Unit
    override fun managerMoneyHidden() = false
    override fun setManagerMoneyHidden(hidden: Boolean) = Unit
}

internal class FixedRuntimeModeStore(private var current: RuntimeMode) : RuntimeModeStore {
    override fun mode() = current
    override fun setMode(mode: RuntimeMode) {
        current = mode
    }
}

// File-backed Desktop database (resolved through the provider for `mode`) seeded with one enrolled device,
// its site, policy and a small catalog.
internal class DesktopUseCaseFixture(dir: Path, val mode: RuntimeMode = RuntimeMode.SANDBOX) : AutoCloseable {
    val provider = DesktopDatabaseProvider(FixedRuntimeModeStore(mode), dataDir = dir)
    val dbPath: Path = DesktopDataPaths.databasePath(mode, dir)
    val db: DesktopPosDatabase = provider.database(mode)
    val runner: DesktopTransactionRunner = provider.transactionRunner(mode)
    val settings = FakeLocalSettings()

    val agua = ProductEntity(
        "prod-agua", "AGUA600", "7501000000017", "Agua natural 600 ml", "Bebidas", "PIECE",
        "15.00", "8.00", true, "24", "6", "CONTROLLED", 0,
    )
    val sandwich = ProductEntity(
        "prod-sandwich", "SAND01", null, "Sándwich de jamón", "Comida", "PIECE",
        "35.00", "20.00", true, "0", "0", "NOT_CONTROLLED", null,
    )
    val galleta = ProductEntity(
        "prod-galleta", "GALL01", null, "Galleta de avena", "Snacks", "PIECE",
        "12.00", "5.00", true, "1", "0", "CONTROLLED", 0,
    )
    val retirado = ProductEntity(
        "prod-retirado", "RET01", null, "Producto retirado", "Snacks", "PIECE",
        "10.00", "4.00", false, "5", "0", "CONTROLLED", 0,
    )

    val manager = LocalUser("m-1", "Gerente Demo", "MANAGER", "hash", true)

    suspend fun seed(
        withDevice: Boolean = true,
        deviceSiteId: String? = "site-1",
        withSite: Boolean = true,
        stockless: Boolean = false,
    ) {
        runner.write {
            if (withSite) catalogDao().upsertSite(SiteEntity("site-1", "Sede Demo", "Calle 1", "MXN"))
            if (withDevice) {
                userAndDeviceDao().upsertDevice(
                    DeviceEntity("dev-1", "Caja 1", "C1", nextEventSequence = 1L, siteId = deviceSiteId, status = "ACTIVE"),
                )
            }
            catalogDao().upsertPolicy(
                PosPolicyEntity(
                    siteId = "site-1",
                    allowNegativeStock = true,
                    allowOpenProducts = true,
                    defaultNegativeStockLimit = null,
                    staleCatalogWarnHours = 24,
                    staleCatalogBlockHours = 72,
                    openAmountCategoriesJson = """["Bebidas"]""",
                    stockless = stockless,
                ),
            )
            catalogDao().upsertProducts(listOf(agua, sandwich, galleta, retirado))
        }
    }

    // Cart line for a catalog product, priced from the local catalog like the register does.
    fun catalogLine(product: ProductEntity, quantity: Int) = CartLine(
        productId = product.id,
        name = product.name,
        category = product.saleCategory,
        unitPriceCentavos = Money.fromInput(product.price)!!,
        stockPolicy = product.stockPolicy,
        quantity = quantity,
    )

    // Row count per table, used to prove that rejected or rolled-back operations wrote nothing.
    suspend fun rowCounts(): Map<String, Long> = DesktopPosDatabase.ALL_TABLES.associateWith { table ->
        db.useReaderConnection { connection ->
            connection.usePrepared("SELECT COUNT(*) FROM `$table`") { statement ->
                statement.step()
                statement.getLong(0)
            }
        }
    }

    // Installs a temporary trigger on the writer connection that aborts every insert into the table.
    suspend fun abortInsertsInto(table: String) {
        db.useWriterConnection { connection ->
            connection.execSQL(
                "CREATE TEMP TRIGGER fail_$table BEFORE INSERT ON `$table` BEGIN SELECT RAISE(ABORT, 'forced'); END",
            )
        }
    }

    override fun close() = provider.close()
}
