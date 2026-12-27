package io.github.alexistrejo.pimienta.pos.desktop.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths

// Guards the exported Desktop Room v1 schema and ensures ALL_TABLES stays aligned with it.
// KSP rewrites 1.json on every build, so any entity/column/type/nullability/default/index change at
// version 1 changes the identity hash and fails here. Changing the schema on purpose means a reviewed
// new baseline (and, once Desktop has installed databases, a new version + migration), never a silent edit.
class DesktopSchemaBaselineTest {

    private val schemaDir = Paths.get(
        "schemas",
        "io.github.alexistrejo.pimienta.pos.desktop.data.DesktopPosDatabase",
    )

    @Test
    fun exportedSchemaMatchesV1Baseline() {
        assertTrue("Expected exported schema directory at $schemaDir", Files.isDirectory(schemaDir))
        val jsonFiles = Files.list(schemaDir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".json") }
                .map { it.fileName.toString() }
                .toList()
        }
        assertEquals(listOf("$BASELINE_VERSION.json"), jsonFiles)

        val database = schemaDatabase()
        assertEquals(BASELINE_VERSION, database.getValue("version").jsonPrimitive.content.toInt())
        assertEquals(
            "desktop-data/schemas/.../1.json changed: an entity, column, type, nullability, default or index differs from v1.",
            BASELINE_IDENTITY_HASH,
            database.getValue("identityHash").jsonPrimitive.content,
        )
    }

    @Test
    fun compiledDatabaseCarriesV1Hash() {
        // The generated DesktopPosDatabase_Impl is what runs on Desktop; its hash must match the baseline too.
        val generated = File("build/generated/ksp").walkTopDown()
            .filter { it.name == "DesktopPosDatabase_Impl.kt" }
            .toList()
        assertTrue("DesktopPosDatabase_Impl not found under build/generated/ksp; KSP must run before unit tests.", generated.isNotEmpty())
        val delegate = Regex("""RoomOpenDelegate\(\s*(\d+)\s*,\s*"([0-9a-f]{32})"""")
        generated.forEach { file ->
            val match = delegate.find(file.readText()) ?: error("No RoomOpenDelegate(version, hash) in ${file.path}")
            assertEquals("${file.path} version", BASELINE_VERSION.toString(), match.groupValues[1])
            assertEquals("${file.path} identity hash", BASELINE_IDENTITY_HASH, match.groupValues[2])
        }
    }

    @Test
    fun allTablesListMatchesExportedSchemaExactly() {
        val schemaTables = schemaDatabase()
            .getValue("entities").jsonArray
            .map { it.jsonObject.getValue("tableName").jsonPrimitive.content }
            .toSet()

        assertEquals(BASELINE_TABLE_COUNT, schemaTables.size)
        assertEquals(schemaTables, DesktopPosDatabase.ALL_TABLES.toSet())
        assertEquals(schemaTables.size, DesktopPosDatabase.ALL_TABLES.size)
    }

    // Parsed "database" object of the exported v1 schema.
    private fun schemaDatabase() =
        Json.parseToJsonElement(Files.readString(schemaDir.resolve("$BASELINE_VERSION.json"))).jsonObject
            .getValue("database").jsonObject

    companion object {
        const val BASELINE_VERSION = 1
        const val BASELINE_IDENTITY_HASH = "0644663ed212110f2f6286e694b637e6"
        const val BASELINE_TABLE_COUNT = 21
    }
}
