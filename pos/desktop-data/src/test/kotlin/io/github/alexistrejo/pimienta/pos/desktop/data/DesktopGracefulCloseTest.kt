package io.github.alexistrejo.pimienta.pos.desktop.data

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import io.github.alexistrejo.pimienta.pos.data.local.RuntimeModeStore
import io.github.alexistrejo.pimienta.pos.desktop.data.entity.SiteEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path

// Shutdown lets running writes commit, refuses new ones and never reopens a database afterwards.
class DesktopGracefulCloseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FixedModeStore(private val mode: RuntimeMode) : RuntimeModeStore {
        override fun mode(): RuntimeMode = mode
        override fun setMode(mode: RuntimeMode) = Unit
    }

    private fun provider(dir: Path) = DesktopDatabaseProvider(FixedModeStore(RuntimeMode.PRODUCTION), dir)

    @Test
    fun waitsForAnInFlightWriteToCommitBeforeClosing() = runBlocking {
        val dir = tempFolder.newFolder().toPath()
        val provider = provider(dir)
        val runner = provider.transactionRunner()
        val insideWrite = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        val write = async(Dispatchers.IO) {
            runner.write {
                catalogDao().upsertSite(SiteEntity("site-1", "Sede Norte", "Calle 1", "MXN"))
                insideWrite.complete(Unit)
                release.await()
            }
        }
        withTimeout(5_000) { insideWrite.await() }

        val closing = async(Dispatchers.IO) { provider.closeGracefully(5_000) }
        assertEquals(1, provider.writeGate.activeWrites)
        release.complete(Unit)

        assertTrue(closing.await())
        write.await()

        val reopened = DesktopPosDatabase.open(DesktopDataPaths.databasePath(RuntimeMode.PRODUCTION, dir))
        try {
            assertEquals("Sede Norte", reopened.catalogDao().currentSite()?.name)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun refusesWritesAndReopeningAfterShutdown() = runBlocking {
        val provider = provider(tempFolder.newFolder().toPath())
        val runner = provider.transactionRunner()
        assertTrue(provider.closeGracefully(1_000))

        try {
            runner.write { catalogDao().upsertSite(SiteEntity("late", "Tarde", "Calle 2", "MXN")) }
            fail("A write after shutdown must be refused")
        } catch (expected: DesktopDatabaseClosingException) {
        }
        try {
            provider.database()
            fail("The provider must not reopen a database after shutdown")
        } catch (expected: DesktopDatabaseClosingException) {
        }
        assertEquals(0, provider.writeGate.activeWrites)
    }

    @Test
    fun reportsWhenAWriteOutlivesTheTimeout() = runBlocking {
        val provider = provider(tempFolder.newFolder().toPath())
        val gate = provider.writeGate
        gate.enter()
        try {
            assertFalse(provider.closeGracefully(50))
        } finally {
            gate.exit()
        }
    }
}
