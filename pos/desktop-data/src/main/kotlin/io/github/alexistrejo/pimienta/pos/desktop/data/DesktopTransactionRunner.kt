package io.github.alexistrejo.pimienta.pos.desktop.data

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

// Runs atomic write transactions on Room JVM with immediate write locking and no nesting.
// The block receives the protected database as receiver so its DAOs always belong to this transaction.
// The gate lets shutdown wait for running writes and refuse new ones before the database closes.
class DesktopTransactionRunner(
    val database: DesktopPosDatabase,
    private val gate: DesktopWriteGate = DesktopWriteGate(),
) {

    // Executes block inside a single IMMEDIATE transaction under NonCancellable.
    suspend fun <T> write(block: suspend DesktopPosDatabase.() -> T): T = withContext(NonCancellable) {
        gate.enter()
        try {
            database.useWriterConnection { transactor ->
                if (transactor.inTransaction()) {
                    throw IllegalStateException("Nested transactions are not allowed in DesktopTransactionRunner")
                }
                transactor.immediateTransaction {
                    database.block()
                }
            }
        } finally {
            gate.exit()
        }
    }
}
