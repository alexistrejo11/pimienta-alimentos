package io.github.alexistrejo.pimienta.pos.data.local

import io.github.alexistrejo.pimienta.pos.data.local.RoomSchemaBaselineTest.Companion.BASELINE_IDENTITY_HASH
import io.github.alexistrejo.pimienta.pos.data.local.RoomSchemaBaselineTest.Companion.BASELINE_TABLES
import io.github.alexistrejo.pimienta.pos.data.local.RoomSchemaBaselineTest.Companion.BASELINE_VERSION
import io.github.alexistrejo.pimienta.pos.data.local.RoomSchemaBaselineTest.Companion.schemaJson
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// Host-side checks of the committed v21 fixture: its physical schema equals Room's v21 export and its
// representative data (closed shift, open shift, pending outbox, print jobs) is intact.
// Opening it through Room itself is covered by PosV21FixtureInstrumentedTest on a device.
class PosV21FixtureTest {

    private lateinit var connection: Connection

    @Before
    fun open() {
        assertTrue("Missing ${FIXTURE.path}; run tools/db-fixtures/generate_v21_fixture.py", FIXTURE.isFile)
        connection = DriverManager.getConnection("jdbc:sqlite:file:${FIXTURE.absolutePath}?mode=ro")
    }

    @After
    fun close() = connection.close()

    @Test
    fun fixtureIsAV21RoomDatabaseWithBaselineHash() {
        assertEquals(BASELINE_VERSION, long("PRAGMA user_version").toInt())
        assertEquals(BASELINE_IDENTITY_HASH, string("SELECT identity_hash FROM room_master_table WHERE id = 42"))
        assertEquals("ok", string("PRAGMA integrity_check"))
    }

    @Test
    fun fixtureSchemaEqualsRoomV21Export() {
        // sqlite_master keeps the CREATE text minus "IF NOT EXISTS", so each statement must match Room's export exactly.
        val expected = mutableMapOf<String, String>()
        schemaJson(BASELINE_VERSION)["entities"]!!.jsonArray.forEach { element ->
            val entity = element.jsonObject
            val table = entity["tableName"]!!.jsonPrimitive.content
            expected["table:$table"] = roomSql(entity["createSql"]!!.jsonPrimitive.content, table)
            entity["indices"]?.jsonArray?.forEach { index ->
                val name = index.jsonObject["name"]!!.jsonPrimitive.content
                expected["index:$name"] = roomSql(index.jsonObject["createSql"]!!.jsonPrimitive.content, table)
            }
        }
        val actual = rows("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL AND name != 'room_master_table'") {
            "${it.getString(1)}:${it.getString(2)}" to it.getString(3)
        }.toMap()
        assertEquals(expected, actual)
        assertEquals(BASELINE_TABLES + "room_master_table", rows("SELECT name FROM sqlite_master WHERE type = 'table'") { it.getString(1) }.toSet())
    }

    @Test
    fun fixtureKeepsRepresentativeRows() {
        assertEquals(EXPECTED_ROW_COUNTS, BASELINE_TABLES.associateWith { long("SELECT COUNT(*) FROM `$it`").toInt() })
    }

    @Test
    fun fixtureHasOneOpenShiftWithPendingSyncAndPrintWork() {
        assertEquals(listOf(OPEN_SHIFT), rows("SELECT id FROM shift WHERE status = 'OPEN'") { it.getString(1) })
        // Same status sets as OperationsDao.pendingEventCount and OperationsDao.pendingPrintJobs.
        assertEquals(4L, long("SELECT COUNT(*) FROM outbox_event WHERE status IN ('PENDING', 'IN_FLIGHT', 'FAILED_RETRYABLE', 'RETRY')"))
        assertEquals(3L, long("SELECT COUNT(*) FROM print_job WHERE status IN ('PENDING', 'FAILED')"))
        assertEquals(11L, long("SELECT nextEventSequence FROM device"))
        assertEquals(10L, long("SELECT MAX(sequence) FROM outbox_event"))
        assertEquals(6_500L, long("SELECT COALESCE(SUM(totalCentavos), 0) FROM sale WHERE shiftId = '$OPEN_SHIFT' AND paymentMethod = 'CASH' AND status != 'CANCELLED'"))
        assertEquals(1L, long("SELECT COUNT(*) FROM sale WHERE shiftId = '$OPEN_SHIFT' AND status = 'CANCELLED'"))
    }

    @Test
    fun fixtureContainsNoRealPinHashes() {
        assertEquals(listOf("fixture-not-a-real-pin-hash"), rows("SELECT DISTINCT pinHash FROM local_user") { it.getString(1) })
    }

    private fun roomSql(createSql: String, table: String) =
        createSql.replace("\${TABLE_NAME}", table).replace(" IF NOT EXISTS ", " ")

    private fun long(sql: String): Long = connection.createStatement().use { st -> st.executeQuery(sql).use { it.next(); it.getLong(1) } }

    private fun string(sql: String): String = connection.createStatement().use { st -> st.executeQuery(sql).use { it.next(); it.getString(1) } }

    private fun <T> rows(sql: String, map: (java.sql.ResultSet) -> T): List<T> = connection.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(map(rs)) } }
    }

    companion object {
        val FIXTURE = File("src/androidTest/assets/fixtures/pos-v21-fixture.db")
        const val OPEN_SHIFT = "0be70000-0000-4000-8000-000000000002"

        val EXPECTED_ROW_COUNTS = mapOf(
            "site" to 1, "product" to 3, "bootstrap_snapshot" to 1, "local_user" to 3, "device" to 1, "shift" to 2,
            "sale" to 5, "sale_line" to 6, "payment" to 5, "sale_discount" to 1, "cash_withdrawal" to 1,
            "inventory_movement" to 2, "outbox_event" to 10, "print_job" to 6, "cash_count_attempt" to 1,
            "shift_close" to 1, "sale_cancellation" to 1, "sync_state" to 1, "telemetry_event" to 1,
            "catalog_category" to 3, "pos_policy" to 1,
        )
    }
}
