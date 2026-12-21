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

    @Test
    fun purgeSoftDeletedRemovesOnlyMarkedEntriesAndTheirVersions() =
        runTest {
            StoredDatabase.open(context, key, name).use { open ->
                val dao = open.db.entryDao()
                dao.insertWithFirstVersion(entry("live", "lv1"), version("lv1", "live"))
                dao.insertWithFirstVersion(entry("gone", "gv1"), version("gone1", "gone").copy(id = "gv1"))
                dao.insertVersion(version("gv2", "gone").copy(versionNo = 2))
                open.db.openHelper.writableDatabase
                    .execSQL("UPDATE entries SET deleted_at = 5000 WHERE id = 'gone'")

                open.purgeSoftDeleted()

                assertEquals(1, dao.observeLiveCount().first())
                assertEquals(1, dao.versionsOf("live").size)
                assertTrue(dao.versionsOf("gone").isEmpty())
                open.db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM entries").use { c ->
                    c.moveToFirst()
                    assertEquals(1, c.getInt(0))
                }
            }
        }

    private fun entry(
        id: String = "e1",
        currentVersionId: String = "v1",
    ) = EntryEntity(id = id, currentVersionId = currentVersionId, createdAt = 1_000)

    private fun version(
        id: String = "v1",
        entryId: String = "e1",
    ) = EntryVersionEntity(
        id = id,
        entryId = entryId,
        versionNo = 1,
        title = "Email",
        passwordCt = byteArrayOf(1, 2, 3),
        passwordNonce = ByteArray(12),
        createdAt = 1_000,
    )
}
