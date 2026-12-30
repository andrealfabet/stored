package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration scaffold (REQ-5.8). Every future schema version adds a test here that creates the previous
 * version from its committed JSON, runs the explicit Migration and validates the result. For now it proves
 * the v1 JSON builds a SQLCipher database that Room and StoredDatabase accept.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-migration-test.db"
    private val key = ByteArray(32) { (it * 5 + 1).toByte() }

    @get:Rule
    val helper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            StoredDatabase::class.java,
            emptyList(),
            SupportOpenHelperFactory(StoredDatabase.rawKeySpec(key)),
        )

    @Before
    @After
    fun deleteDatabase() {
        context.deleteDatabase(name)
    }

    @Test
    fun createsVersion1FromSchemaJsonAndValidates() {
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO entries (id, current_version_id, created_at) VALUES ('e1', 'v1', 1000)",
            )
            db.query("SELECT sort_index FROM entries WHERE id = 'e1'").use { c ->
                c.moveToFirst()
                assertEquals(0, c.getInt(0))
            }
        }
        // Validates tables, columns, indices and foreign keys against the v1 JSON.
        helper.runMigrationsAndValidate(name, 1, true).close()
    }

    @Test
    fun storedDatabaseOpensDatabaseBuiltFromSchemaJson() {
        helper.createDatabase(name, 1).close()
        StoredDatabase.open(context, key, name).use { open ->
            assertEquals(1, open.db.openHelper.readableDatabase.version)
        }
    }
}
