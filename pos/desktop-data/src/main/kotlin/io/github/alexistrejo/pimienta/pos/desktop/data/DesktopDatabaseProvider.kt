package io.github.alexistrejo.pimienta.pos.desktop.data

import androidx.room.execSQL
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeModeStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.nio.file.Path

// Holds at most one live DesktopPosDatabase instance per runtime mode (production vs training).
class DesktopDatabaseProvider(
    val modes: RuntimeModeStore,
    private val dataDir: Path = DesktopDataPaths.defaultDataDir(),
) {
    private val lock = Any()
    private var training: DesktopPosDatabase? = null
    private var production: DesktopPosDatabase? = null

    fun database(mode: RuntimeMode = modes.mode()): DesktopPosDatabase = synchronized(lock) {
        when (mode) {
            RuntimeMode.SANDBOX -> training ?: DesktopPosDatabase.open(
                DesktopDataPaths.databasePath(RuntimeMode.SANDBOX, dataDir),
            ).also { training = it }

            RuntimeMode.PRODUCTION -> production ?: DesktopPosDatabase.open(
                DesktopDataPaths.databasePath(RuntimeMode.PRODUCTION, dataDir),
            ).also { production = it }
        }
    }

    // Resolves the mode once; use cases read and write only through the returned runner's database.
    fun transactionRunner(mode: RuntimeMode = modes.mode()): DesktopTransactionRunner =
        DesktopTransactionRunner(database(mode))

    // Clears all rows in the live training database without touching production.
    suspend fun resetTrainingDatabase(): DesktopPosDatabase {
        val db = database(RuntimeMode.SANDBOX)
        clearAllTables(db)
        return db
    }

    // Deletes every row of ALL_TABLES in one IMMEDIATE transaction; private so only training reset can reach it.
    private suspend fun clearAllTables(db: DesktopPosDatabase) = withContext(NonCancellable) {
        db.useWriterConnection { transactor ->
            if (transactor.inTransaction()) {
                throw IllegalStateException("Cannot reset tables while a transaction is active")
            }
            transactor.immediateTransaction {
                DesktopPosDatabase.ALL_TABLES.forEach { table ->
                    execSQL("DELETE FROM `$table`")
                }
            }
        }
        db.invalidationTracker.refreshAsync()
    }

    fun close(mode: RuntimeMode? = null) = synchronized(lock) {
        when (mode) {
            RuntimeMode.SANDBOX -> {
                training?.close()
                training = null
            }

            RuntimeMode.PRODUCTION -> {
                production?.close()
                production = null
            }

            null -> {
                training?.close()
                production?.close()
                training = null
                production = null
            }
        }
    }
}
