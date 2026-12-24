package io.github.alexistrejo.pimienta.pos.desktop.app

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class DesktopInstanceLockTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun secondAcquireOnTheSameDataDirIsRefusedUntilReleased() {
        val dir = tempFolder.newFolder().toPath()
        val first = DesktopInstanceLock.tryAcquire(dir)
        assertNotNull(first)
        assertNull(DesktopInstanceLock.tryAcquire(dir))

        first!!.close()
        DesktopInstanceLock.tryAcquire(dir)!!.close()
    }

    @Test
    fun differentDataDirsDoNotBlockEachOther() {
        val first = DesktopInstanceLock.tryAcquire(tempFolder.newFolder().toPath())!!
        val second = DesktopInstanceLock.tryAcquire(tempFolder.newFolder().toPath())!!
        second.close()
        first.close()
    }

    // The real case: another OS process holds the lock (here, a child JVM started on the same file).
    @Test
    fun anotherProcessHoldingTheLockBlocksThisOne() {
        val dir = tempFolder.newFolder().toPath()
        val java = File(System.getProperty("java.home"), "bin/java").path
        val child = ProcessBuilder(
            java, "-cp", System.getProperty("java.class.path"),
            HoldLockMain::class.java.name, dir.toString(),
        ).redirectErrorStream(true).start()
        try {
            // The child prints one line once it holds the lock.
            val ready = child.inputStream.bufferedReader().readLine()
            assertNotNull("Child process did not acquire the lock", ready)
            assertNull(DesktopInstanceLock.tryAcquire(dir))
        } finally {
            child.destroy()
            child.waitFor(5, TimeUnit.SECONDS)
        }
        // The OS frees the lock when the holder exits, even without a clean close.
        DesktopInstanceLock.tryAcquire(dir)!!.close()
    }
}

// Entry point for the child JVM in anotherProcessHoldingTheLockBlocksThisOne.
object HoldLockMain {
    @JvmStatic
    fun main(args: Array<String>) {
        DesktopInstanceLock.tryAcquire(java.nio.file.Path.of(args[0])) ?: error("lock busy")
        println("locked")
        System.out.flush()
        Thread.sleep(60_000)
    }
}
