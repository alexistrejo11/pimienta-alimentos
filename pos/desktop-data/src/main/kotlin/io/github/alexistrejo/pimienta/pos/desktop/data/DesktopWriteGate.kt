package io.github.alexistrejo.pimienta.pos.desktop.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

// Thrown when a write starts after shutdown began; the transaction never opens, so nothing is written.
class DesktopDatabaseClosingException : IllegalStateException("La base local se está cerrando")

/**
 * Counts in-flight write transactions so shutdown can let them commit before the databases close.
 * Once [close] is called, new writes are rejected with [DesktopDatabaseClosingException].
 */
class DesktopWriteGate {
    private val lock = Any()
    private var closing = false
    private val active = MutableStateFlow(0)

    // Registers a write, or rejects it if shutdown already began.
    fun enter() {
        synchronized(lock) {
            if (closing) throw DesktopDatabaseClosingException()
            active.value += 1
        }
    }

    fun exit() {
        synchronized(lock) { active.value -= 1 }
    }

    fun close() {
        synchronized(lock) { closing = true }
    }

    val activeWrites: Int get() = active.value

    // Suspends until every write that entered before [close] has finished.
    suspend fun awaitIdle() {
        active.first { it == 0 }
    }
}
