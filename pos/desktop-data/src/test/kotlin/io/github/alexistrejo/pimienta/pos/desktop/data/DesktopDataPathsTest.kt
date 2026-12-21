package io.github.alexistrejo.pimienta.pos.desktop.data

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.nio.file.Paths

class DesktopDataPathsTest {

    @Test
    fun resolvesWindowsAppDataDirectory() {
        val dir = DesktopDataPaths.defaultDataDir(
            osName = "Windows 11",
            env = mapOf("APPDATA" to "C:\\Users\\caja\\AppData\\Roaming"),
            userHome = "C:\\Users\\caja",
        )
        assertEquals(Paths.get("C:\\Users\\caja\\AppData\\Roaming", "PimientaPOS"), dir)
    }

    @Test
    fun resolvesLinuxDefaultDataDirectory() {
        val dir = DesktopDataPaths.defaultDataDir(
            osName = "Linux",
            env = emptyMap(),
            userHome = "/home/caja",
        )
        assertEquals(Paths.get("/home/caja", ".local", "share", "pimienta-pos"), dir)
    }

    @Test
    fun separatesProductionAndTrainingDatabaseFiles() {
        val baseDir = Paths.get("/tmp/pimienta-test")
        val prod = DesktopDataPaths.databasePath(RuntimeMode.PRODUCTION, baseDir)
        val training = DesktopDataPaths.databasePath(RuntimeMode.SANDBOX, baseDir)

        assertNotEquals(prod, training)
        assertEquals(DesktopDataPaths.PRODUCTION_DB_NAME, prod.fileName.toString())
        assertEquals(DesktopDataPaths.TRAINING_DB_NAME, training.fileName.toString())
    }
}
