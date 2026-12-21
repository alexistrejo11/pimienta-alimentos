package io.github.alexistrejo.pimienta.pos.desktop.data

import io.github.alexistrejo.pimienta.pos.data.local.RuntimeMode
import java.nio.file.Path
import java.nio.file.Paths

// Resolves OS-appropriate data directories and separate database files for production and training.
object DesktopDataPaths {
    const val PRODUCTION_DB_NAME = "pimienta-pos-production.db"
    const val TRAINING_DB_NAME = "pimienta-pos-training.db"

    // Computes the Desktop app data directory for Windows (%APPDATA%/PimientaPOS) or Linux (~/.local/share/pimienta-pos).
    fun defaultDataDir(
        osName: String = System.getProperty("os.name").orEmpty(),
        env: Map<String, String> = System.getenv(),
        userHome: String = System.getProperty("user.home").orEmpty(),
    ): Path {
        val normalizedOs = osName.lowercase()
        return if (normalizedOs.contains("win")) {
            val appData = env["APPDATA"]?.takeIf { it.isNotBlank() }
            if (appData != null) {
                Paths.get(appData, "PimientaPOS")
            } else {
                Paths.get(userHome, "AppData", "Roaming", "PimientaPOS")
            }
        } else {
            val xdgDataHome = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
            if (xdgDataHome != null) {
                Paths.get(xdgDataHome, "pimienta-pos")
            } else {
                Paths.get(userHome, ".local", "share", "pimienta-pos")
            }
        }
    }

    // Returns the database file path for the given runtime mode inside dataDir.
    fun databasePath(mode: RuntimeMode, dataDir: Path = defaultDataDir()): Path {
        val fileName = when (mode) {
            RuntimeMode.PRODUCTION -> PRODUCTION_DB_NAME
            RuntimeMode.SANDBOX -> TRAINING_DB_NAME
        }
        return dataDir.resolve(fileName)
    }
}
