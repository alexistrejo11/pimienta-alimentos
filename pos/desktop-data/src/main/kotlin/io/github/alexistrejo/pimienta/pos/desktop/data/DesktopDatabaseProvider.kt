package io.github.alexistrejo.pimienta.pos.desktop.data

import androidx.room.execSQL
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeModeStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path

// Holds at most one live DesktopPosDatabase instance per runtime mode (production vs training).
class DesktopDatabaseProvider(
    val modes: RuntimeModeStore,
    private val dataDir: Path = DesktopDataPaths.defaultDataDir(),
) {
    private val lock = Any()
    private var training: DesktopPosDatabase? = null
    private var production: DesktopPosDatabase? = null

    // Shared by every runner of both modes, so shutdown sees all in-flight writes.
    val writeGate = DesktopWriteGate()

    // Set by closeGracefully so a late background task cannot reopen a database during shutdown.
    private var shutDown = false

    fun database(mode: RuntimeMode = modes.mode()): DesktopPosDatabase = synchronized(lock) {
        if (shutDown) throw DesktopDatabaseClosingException()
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
        DesktopTransactionRunner(database(mode), writeGate)

    // Clears all rows in the live training database without touching production.
    suspend fun resetTrainingDatabase(): DesktopPosDatabase {
        val db = database(RuntimeMode.SANDBOX)
        clearAllTables(db)
        return db
    }

    // Deletes every row of ALL_TABLES in one IMMEDIATE transaction; private so only training reset can reach it.
    private suspend fun clearAllTables(db: DesktopPosDatabase) = withContext(NonCancellable) {
        writeGate.enter()
        try {
            deleteAllRows(db)
        } finally {
            writeGate.exit()
        }
        db.invalidationTracker.refreshAsync()
    }

    private suspend fun deleteAllRows(db: DesktopPosDatabase) {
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
    }

    /**
     * Shutdown path: refuses new writes, waits up to [timeoutMillis] for running ones to commit,
     * then closes both databases. Returns false if a write was still running when time ran out
     * (SQLite then rolls it back, so it is lost entirely, never half-written).
     */
    suspend fun closeGracefully(timeoutMillis: Long): Boolean {
        writeGate.close()
        val drained = withTimeoutOrNull(timeoutMillis) { writeGate.awaitIdle() } != null
        synchronized(lock) {
            shutDown = true
            close()
        }
        return drained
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
