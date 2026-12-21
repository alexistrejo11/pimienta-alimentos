package io.github.alexistrejo.pimienta.pos.desktop.data

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.alexistrejo.pimienta.pos.desktop.data.dao.CatalogDao
import io.github.alexistrejo.pimienta.pos.desktop.data.dao.OperationsDao
import io.github.alexistrejo.pimienta.pos.desktop.data.dao.SyncAndPrintDao
import io.github.alexistrejo.pimienta.pos.desktop.data.dao.UserAndDeviceDao
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.BootstrapEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashCountAttemptEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CashWithdrawalEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.CatalogCategoryEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.DeviceEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.InventoryMovementEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.LocalUserEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.OutboxEventEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PaymentEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PosPolicyEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.PrintJobEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ProductEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleCancellationEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleDiscountEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SaleLineEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftCloseEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.ShiftEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SyncStateEntity
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.TelemetryEventEntity
import kotlinx.coroutines.Dispatchers
import java.nio.file.Files
import java.nio.file.Path

// Independent Room JVM schema (v1) for Desktop POS, separate from Android v21.
@Database(
    entities = [
        SiteEntity::class,
        ProductEntity::class,
        CatalogCategoryEntity::class,
        PosPolicyEntity::class,
        BootstrapEntity::class,
        LocalUserEntity::class,
        DeviceEntity::class,
        ShiftEntity::class,
        SaleEntity::class,
        SaleLineEntity::class,
        PaymentEntity::class,
        SaleDiscountEntity::class,
        SaleCancellationEntity::class,
        CashWithdrawalEntity::class,
        InventoryMovementEntity::class,
        CashCountAttemptEntity::class,
        ShiftCloseEntity::class,
        OutboxEventEntity::class,
        SyncStateEntity::class,
        TelemetryEventEntity::class,
        PrintJobEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class DesktopPosDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun userAndDeviceDao(): UserAndDeviceDao
    abstract fun operationsDao(): OperationsDao
    abstract fun syncAndPrintDao(): SyncAndPrintDao

    companion object {
        // Authoritative table list cleared during training reset; verified against 1.json by tests.
        val ALL_TABLES: List<String> = listOf(
            "site",
            "product",
            "catalog_category",
            "pos_policy",
            "bootstrap_snapshot",
            "local_user",
            "device",
            "shift",
            "sale",
            "sale_line",
            "payment",
            "sale_discount",
            "sale_cancellation",
            "cash_withdrawal",
            "inventory_movement",
            "cash_count_attempt",
            "shift_close",
            "outbox_event",
            "sync_state",
            "telemetry_event",
            "print_job",
        )

        // Opens a file-backed Room JVM database using BundledSQLiteDriver on Dispatchers.IO.
        fun open(databasePath: Path): DesktopPosDatabase {
            databasePath.parent?.let { Files.createDirectories(it) }
            return Room.databaseBuilder<DesktopPosDatabase>(name = databasePath.toAbsolutePath().toString())
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
        }
    }
}
