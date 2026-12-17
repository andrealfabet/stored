package io.github.andrealfabet.stored.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The committed schema JSON v1 must match design.md section 5. Room regenerates the file from the entities
 * on every build, so a drift between entity and design shows up here and in the git diff of 1.json.
 */
class SchemaV1Test {
    private val schema =
        Json
            .parseToJsonElement(File("schemas/io.github.andrealfabet.stored.data.StoredDatabase/1.json").readText())
            .jsonObject["database"]!!
            .jsonObject

    private fun table(name: String): JsonObject =
        schema["entities"]!!.jsonArray.map { it.jsonObject }.single { it["tableName"]!!.jsonPrimitive.content == name }

    /** column name to (affinity, notNull) */
    private fun columns(name: String): Map<String, Pair<String, Boolean>> =
        table(name)["fields"]!!.jsonArray.associate {
            val f = it.jsonObject
            f["columnName"]!!.jsonPrimitive.content to
                (f["affinity"]!!.jsonPrimitive.content to (f["notNull"]?.jsonPrimitive?.booleanOrNull ?: false))
        }

    @Test
    fun versionIsOneAndOnlyTwoTables() {
        assertEquals(1, schema["version"]!!.jsonPrimitive.int)
        assertEquals(
            setOf("entries", "entry_versions"),
            schema["entities"]!!.jsonArray.map { it.jsonObject["tableName"]!!.jsonPrimitive.content }.toSet(),
        )
    }

    @Test
    fun entriesColumns() {
        assertEquals(
            mapOf(
                "id" to ("TEXT" to true),
                "current_version_id" to ("TEXT" to true),
                "sort_index" to ("INTEGER" to true),
                "created_at" to ("INTEGER" to true),
                "deleted_at" to ("INTEGER" to false),
            ),
            columns("entries"),
        )
        val sortIndex =
            table("entries")["fields"]!!.jsonArray.map { it.jsonObject }.single {
                it["columnName"]!!.jsonPrimitive.content == "sort_index"
            }
        assertEquals("0", sortIndex["defaultValue"]!!.jsonPrimitive.content)
    }

    @Test
    fun entryVersionsColumns() {
        assertEquals(
            mapOf(
                "id" to ("TEXT" to true),
                "entry_id" to ("TEXT" to true),
                "version_no" to ("INTEGER" to true),
                "title" to ("TEXT" to true),
                "url" to ("TEXT" to false),
                "username" to ("TEXT" to false),
                "password_ct" to ("BLOB" to true),
                "password_nonce" to ("BLOB" to true),
                "created_at" to ("INTEGER" to true),
                "change_note" to ("TEXT" to false),
            ),
            columns("entry_versions"),
        )
    }

    @Test
    fun noPlaintextPasswordColumn() {
        val all = columns("entries").keys + columns("entry_versions").keys
        assertTrue(all.none { it == "password" || it == "password_plain" })
    }

    @Test
    fun keysIndicesAndCascade() {
        assertEquals(listOf("id"), primaryKey("entries"))
        assertEquals(listOf("id"), primaryKey("entry_versions"))

        val fk = table("entry_versions")["foreignKeys"]!!.jsonArray.single().jsonObject
        assertEquals("entries", fk["table"]!!.jsonPrimitive.content)
        assertEquals("CASCADE", fk["onDelete"]!!.jsonPrimitive.content)
        assertEquals(listOf("entry_id"), fk["columns"]!!.jsonArray.map { it.jsonPrimitive.content })

        val versionIndex = table("entry_versions")["indices"]!!.jsonArray.single().jsonObject
        assertTrue(versionIndex["unique"]!!.jsonPrimitive.boolean)
        val versionColumns = versionIndex["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("entry_id", "version_no"), versionColumns)

        val sortIndex = table("entries")["indices"]!!.jsonArray.single().jsonObject
        assertEquals(listOf("sort_index"), sortIndex["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    private fun primaryKey(name: String) =
        table(name)["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content }
}
