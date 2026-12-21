package io.github.alexistrejo.pimienta.pos.data.local

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Fails the build when the Room schema shipped to tablets changes by accident.
// Room stores this identity hash in every installed database and refuses to open a file whose hash
// differs at the same version, so any entity/column/type/nullability/default/index change shows up here.
// Changing the schema on purpose means a new version + migration + a new baseline, never editing these constants.
class RoomSchemaBaselineTest {

    @Test
    fun exportedSchemaMatchesV21Baseline() {
        val database = schemaJson(BASELINE_VERSION)
        assertEquals(BASELINE_VERSION, database["version"]!!.jsonPrimitive.int)
        assertEquals(
            "app/schemas/.../21.json changed: an entity, column, type, nullability, default or index differs from v21.",
            BASELINE_IDENTITY_HASH,
            database["identityHash"]!!.jsonPrimitive.content,
        )
        val tables = database["entities"]!!.jsonArray.map { it.jsonObject["tableName"]!!.jsonPrimitive.content }.toSet()
        assertEquals(BASELINE_TABLES, tables)
    }

    @Test
    fun onlyTheV21SchemaIsExported() {
        // A version bump makes Room export 22.json next to 21.json; that must be a deliberate, reviewed change.
        val versions = SCHEMA_DIR.listFiles { file -> file.extension == "json" }.orEmpty().map { it.nameWithoutExtension }.toSet()
        assertEquals(setOf(BASELINE_VERSION.toString()), versions)
    }

    @Test
    fun compiledDatabaseCarriesV21Hash() {
        // The generated PosDatabase_Impl is what actually runs on tablets; its hash must match the baseline too.
        val generated = File("build/generated/ksp").walkTopDown()
            .filter { it.name == "PosDatabase_Impl.kt" || it.name == "PosDatabase_Impl.java" }
            .toList()
        assertTrue("PosDatabase_Impl not found under build/generated/ksp; KSP must run before unit tests.", generated.isNotEmpty())
        val delegate = Regex("""RoomOpenDelegate\(\s*(\d+)\s*,\s*"([0-9a-f]{32})"""")
        generated.forEach { file ->
            val match = delegate.find(file.readText()) ?: error("No RoomOpenDelegate(version, hash) in ${file.path}")
            assertEquals("${file.path} version", BASELINE_VERSION.toString(), match.groupValues[1])
            assertEquals("${file.path} identity hash", BASELINE_IDENTITY_HASH, match.groupValues[2])
        }
    }

    companion object {
        const val BASELINE_VERSION = 21
        const val BASELINE_IDENTITY_HASH = "1c12ae8839f6149404b63720eed89235"

        val SCHEMA_DIR = File("schemas/io.github.alexistrejo.pimienta.pos.data.local.PosDatabase")

        val BASELINE_TABLES = setOf(
            "site", "product", "bootstrap_snapshot", "local_user", "device", "shift", "sale", "sale_line",
            "payment", "sale_discount", "cash_withdrawal", "inventory_movement", "outbox_event", "print_job",
            "cash_count_attempt", "shift_close", "sale_cancellation", "sync_state", "telemetry_event",
            "catalog_category", "pos_policy",
        )

        // Parsed "database" object of an exported Room schema file.
        fun schemaJson(version: Int) =
            Json.parseToJsonElement(File(SCHEMA_DIR, "$version.json").readText()).jsonObject["database"]!!.jsonObject
    }
}
