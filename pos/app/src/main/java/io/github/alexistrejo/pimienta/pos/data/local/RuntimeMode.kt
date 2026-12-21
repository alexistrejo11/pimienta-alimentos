package io.github.alexistrejo.pimienta.pos.data.local

import android.content.Context
import io.github.alexistrejo.pimienta.pos.BuildConfig
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// Platform-specific builder for Room databases so Android and JVM Desktop can supply their own driver.
fun interface PosDatabaseFactory {
    fun create(databaseName: String): PosDatabase
}

// Android Room builder using application context and the v1..v21 migration chain.
class AndroidPosDatabaseFactory(private val context: Context) : PosDatabaseFactory {
    override fun create(databaseName: String): PosDatabase = PosDatabase.create(context, databaseName)
}

// Android SharedPreferences implementation of RuntimeModeStore.
class AndroidRuntimeModeStore(context: Context) : RuntimeModeStore {
    private val prefs = context.applicationContext.getSharedPreferences("pos-runtime-mode", Context.MODE_PRIVATE)

    override fun mode(): RuntimeMode {
        val value = prefs.getString("mode", null)
        return if (value == null) {
            if (BuildConfig.DEBUG) RuntimeMode.SANDBOX else RuntimeMode.PRODUCTION
        } else {
            runCatching { RuntimeMode.valueOf(value) }.getOrDefault(RuntimeMode.PRODUCTION)
        }
    }

    override fun setMode(mode: RuntimeMode) {
        prefs.edit().putString("mode", mode.name).apply()
    }
}

// One-time Android file migration from legacy single-DB and sandbox filenames to training/production.
object AndroidLegacyDatabaseMigrator {
    private const val LEGACY_SANDBOX_DB_NAME = "pimienta-pos-sandbox.db"

    fun migrateIfNeeded(context: Context) {
        val app = context.applicationContext
        val migrationPrefs = app.getSharedPreferences("pos-database-migration", Context.MODE_PRIVATE)
        migrateLegacyDatabase(app, migrationPrefs)
        migrateSandboxToTrainingDatabase(app, migrationPrefs)
    }

    private fun migrateLegacyDatabase(context: Context, migrationPrefs: android.content.SharedPreferences) {
        val legacy = context.getDatabasePath("pimienta-pos.db")
        val target = context.getDatabasePath(LEGACY_SANDBOX_DB_NAME)
        if (migrationPrefs.getBoolean("legacy-to-sandbox", false)) return
        if (!legacy.exists() || target.exists()) {
            migrationPrefs.edit().putBoolean("legacy-to-sandbox", true).apply()
            return
        }
        move(legacy, target)
        move(File(legacy.path + "-wal"), File(target.path + "-wal"))
        move(File(legacy.path + "-shm"), File(target.path + "-shm"))
        if (target.exists()) migrationPrefs.edit().putBoolean("legacy-to-sandbox", true).apply()
    }

    private fun migrateSandboxToTrainingDatabase(context: Context, migrationPrefs: android.content.SharedPreferences) {
        if (migrationPrefs.getBoolean("sandbox-to-training", false)) return
        val legacySandbox = context.getDatabasePath(LEGACY_SANDBOX_DB_NAME)
        val training = context.getDatabasePath(PosDatabaseProvider.TRAINING_DB_NAME)
        if (legacySandbox.exists() && !training.exists()) {
            move(legacySandbox, training)
            move(File(legacySandbox.path + "-wal"), File(training.path + "-wal"))
            move(File(legacySandbox.path + "-shm"), File(training.path + "-shm"))
        }
        migrationPrefs.edit().putBoolean("sandbox-to-training", true).apply()
    }

    private fun move(source: File, target: File) {
        if (!source.exists() || target.exists()) return
        runCatching { Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE) }
            .recoverCatching { Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING) }
    }
}

// Holds at most one Room instance per database file for the process lifetime.
class PosDatabaseProvider(
    val modes: RuntimeModeStore,
    private val databaseFactory: PosDatabaseFactory,
) {
    // Android convenience constructor preserving existing callers and instrumented tests.
    constructor(context: Context) : this(
        modes = AndroidRuntimeModeStore(context),
        databaseFactory = AndroidPosDatabaseFactory(context),
    ) {
        AndroidLegacyDatabaseMigrator.migrateIfNeeded(context)
    }

    private val lock = Any()
    private var sandbox: PosDatabase? = null
    private var production: PosDatabase? = null

    fun database(mode: RuntimeMode = modes.mode()): PosDatabase = synchronized(lock) {
        when (mode) {
            RuntimeMode.SANDBOX -> sandbox ?: databaseFactory.create(TRAINING_DB_NAME).also { sandbox = it }
            RuntimeMode.PRODUCTION -> production ?: databaseFactory.create(PRODUCTION_DB_NAME).also { production = it }
        }
    }

    fun close(mode: RuntimeMode? = null) = synchronized(lock) {
        when (mode) {
            RuntimeMode.SANDBOX -> sandbox?.close().also { sandbox = null }
            RuntimeMode.PRODUCTION -> production?.close().also { production = null }
            null -> {
                sandbox?.close()
                production?.close()
                sandbox = null
                production = null
            }
        }
    }

    // Clears all tables in the training scratch database and returns the live instance.
    fun resetTrainingDatabase(): PosDatabase = synchronized(lock) {
        val db = database(RuntimeMode.SANDBOX)
        db.clearAllTables()
        db
    }

    companion object {
        const val TRAINING_DB_NAME = "pimienta-pos-training.db"
        const val PRODUCTION_DB_NAME = "pimienta-pos-production.db"
    }
}
