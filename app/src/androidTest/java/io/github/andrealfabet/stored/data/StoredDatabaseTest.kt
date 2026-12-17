package io.github.andrealfabet.stored.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.entity.EntryEntity
import io.github.andrealfabet.stored.data.entity.EntryVersionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** REQ-5.7: the vault database opens only with dbKey and is not readable as plain SQLite. */
@RunWith(AndroidJUnit4::class)
class StoredDatabaseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-test.db"
    private val key = ByteArray(32) { (it * 11 + 3).toByte() }

    @Before
    @After
    fun deleteDatabase() {
        context.deleteDatabase(name)
    }

    @Test
    fun opensWithDbKeyAndKeepsData() =
        runTest {
            StoredDatabase.open(context, key, name).use { open ->
                open.db.entryDao().insertWithFirstVersion(entry(), version())
                assertEquals(
                    1,
                    open.db
                        .entryDao()
                        .observeLiveCount()
                        .first(),
                )
            }
            StoredDatabase.open(context, key.copyOf(), name).use { open ->
                val versions = open.db.entryDao().versionsOf("e1")
                assertEquals("Email", versions.single().title)
                assertArrayEquals(byteArrayOf(1, 2, 3), versions.single().passwordCt)
            }
        }

    @Test
    fun fileIsNotPlainSqlite() =
        runTest {
            StoredDatabase.open(context, key, name).use { open ->
                open.db.entryDao().insertWithFirstVersion(entry(), version())
            }
            val file = context.getDatabasePath(name)
            val header = file.inputStream().use { it.readNBytes(16) }
            assertFalse(header.contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)))
            assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("Email"))
            assertThrows(Exception::class.java) {
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use {
                    it.rawQuery("SELECT count(*) FROM sqlite_master", null).use { c -> c.moveToFirst() }
                }
            }
        }

    @Test
    fun wrongKeyFailsToOpen() =
        runTest {
            StoredDatabase.open(context, key, name).close()
            val wrong = key.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
            assertThrows(Exception::class.java) { StoredDatabase.open(context, wrong, name) }
            // The right key still works afterwards.
            StoredDatabase.open(context, key, name).close()
        }

    @Test
    fun closeClosesDatabase() {
        val open = StoredDatabase.open(context, key, name)
        assertTrue(open.db.isOpen)
        open.close()
        assertFalse(open.db.isOpen)
    }

    private fun entry() = EntryEntity(id = "e1", currentVersionId = "v1", createdAt = 1_000)

    private fun version() =
        EntryVersionEntity(
            id = "v1",
            entryId = "e1",
            versionNo = 1,
            title = "Email",
            passwordCt = byteArrayOf(1, 2, 3),
            passwordNonce = ByteArray(12),
            createdAt = 1_000,
        )
}
