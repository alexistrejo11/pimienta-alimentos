package io.github.alexistrejo.pimienta.pos.desktop.app

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps a second POS process off the same data directory. Android guarantees one app process;
 * a PC does not, and two processes would run two sync and print loops over the same databases.
 * The OS releases the lock when the process exits, even after a crash, so no stale lock is left.
 */
class DesktopInstanceLock private constructor(
    private val file: Path,
    private val channel: FileChannel,
    private val lock: FileLock,
) : AutoCloseable {

    override fun close() {
        lock.release()
        channel.close()
        heldInThisProcess.remove(file)
    }

    companion object {
        const val FILE_NAME = "instance.lock"

        // POSIX locks belong to the process: opening and closing a second channel on the same file
        // would drop the first lock on Linux, so same-process attempts are refused before opening it.
        private val heldInThisProcess = ConcurrentHashMap.newKeySet<Path>()

        // Returns null when another process (or this one) already holds the lock for [dataDir].
        fun tryAcquire(dataDir: Path): DesktopInstanceLock? {
            Files.createDirectories(dataDir)
            val file = dataDir.resolve(FILE_NAME).toAbsolutePath().normalize()
            if (!heldInThisProcess.add(file)) return null
            try {
                val channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
                val lock = channel.tryLock()
                if (lock == null) {
                    channel.close()
                    heldInThisProcess.remove(file)
                    return null
                }
                return DesktopInstanceLock(file, channel, lock)
            } catch (e: Exception) {
                heldInThisProcess.remove(file)
                throw e
            }
        }
    }
}
