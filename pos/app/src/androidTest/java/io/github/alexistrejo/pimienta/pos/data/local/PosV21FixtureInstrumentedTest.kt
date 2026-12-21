package io.github.alexistrejo.pimienta.pos.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Opens the committed anonymized v21 fixture with the production Room builder and checks its data survives.
// Uses its own file name so it never touches pimienta-pos-production.db or pimienta-pos-training.db.
@RunWith(AndroidJUnit4::class)
class PosV21FixtureInstrumentedTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DATABASE_NAME)
        copyFixture()
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DATABASE_NAME)
    }

    // Room compares the stored identity hash with the compiled one and throws if they differ.
    @Test
    fun productionBuilderOpensFixtureAndReadsItsData() {
        PosDatabase.create(context, DATABASE_NAME).useDb { db -> assertFixtureData(db) }
    }

    // Closing and reopening must not run migrations, reset tables, or lose pending outbox and print work.
    @Test
    fun fixtureDataSurvivesCloseAndReopen() {
        PosDatabase.create(context, DATABASE_NAME).useDb { db -> assertFixtureData(db) }
        PosDatabase.create(context, DATABASE_NAME).useDb { db -> assertFixtureData(db) }
    }

    // Without room_master_table Room validates every table, column, type, nullability, default and index
    // against the compiled entities before accepting the file, so this proves the fixture DDL is what Room expects.
    @Test
    fun roomFullSchemaValidationAcceptsFixture() {
        SQLiteDatabase.openDatabase(context.getDatabasePath(DATABASE_NAME).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE room_master_table")
        }
        PosDatabase.create(context, DATABASE_NAME).useDb { db -> assertFixtureData(db) }
    }

    private fun assertFixtureData(db: PosDatabase) {
        val operations = db.operationsDao()
        assertEquals(OPEN_SHIFT, operations.activeShift()?.id)
        assertEquals(4, operations.pendingEventCount())
        assertEquals(3, operations.pendingPrintJobs().size)
        assertEquals(listOf(6L, 7L, 9L, 10L), db.syncDao().eligible(Long.MAX_VALUE, 50).map { it.sequence })
        assertEquals(3, operations.salesForShift(OPEN_SHIFT).size)
        assertEquals(1, operations.cancelledCountForShift(OPEN_SHIFT))
        assertEquals(6_500L, operations.cashSalesForShift(OPEN_SHIFT))
        assertEquals(20_000L, operations.withdrawalsForShift(OPEN_SHIFT))
        assertEquals("CLOSED", operations.findShift(CLOSED_SHIFT)?.status)
        assertEquals(11L, operations.device()?.nextEventSequence)
        assertEquals("cursor-fx-0001", db.syncDao().state()?.changesCursor)
        assertEquals(BASELINE_IDENTITY_HASH, singleString(db, "SELECT identity_hash FROM room_master_table WHERE id = 42"))
        assertEquals(BASELINE_VERSION, singleString(db, "PRAGMA user_version").toInt())
    }

    private fun singleString(db: PosDatabase, sql: String): String =
        db.query(sql, null).use { cursor -> cursor.moveToFirst(); cursor.getString(0) }

    private fun copyFixture() {
        val target = context.getDatabasePath(DATABASE_NAME)
        target.parentFile?.mkdirs()
        // androidTest assets ship in the test APK, so they are read through the instrumentation context.
        InstrumentationRegistry.getInstrumentation().context.assets.open(FIXTURE_ASSET).use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
    }

    private inline fun PosDatabase.useDb(block: (PosDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }

    private companion object {
        const val DATABASE_NAME = "pos-v21-fixture-test.db"
        const val FIXTURE_ASSET = "fixtures/pos-v21-fixture.db"
        const val BASELINE_VERSION = 21
        const val BASELINE_IDENTITY_HASH = "1c12ae8839f6149404b63720eed89235"
        const val OPEN_SHIFT = "0be70000-0000-4000-8000-000000000002"
        const val CLOSED_SHIFT = "c105ed00-0000-4000-8000-000000000001"
    }
}
