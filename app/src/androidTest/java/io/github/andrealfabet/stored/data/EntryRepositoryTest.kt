package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Task 18.3 against Room + SQLCipher: REQ-11.4, REQ-13.7, REQ-13.8, REQ-13.14, REQ-20.3 to REQ-20.6. */
@RunWith(AndroidJUnit4::class)
class EntryRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-entry-repo-test.db"
    private val dbKey = ByteArray(32) { (it * 5 + 1).toByte() }
    private val fieldKey = ByteArray(32) { (it * 3 + 7).toByte() }

    private lateinit var open: OpenDatabase
    private var locked = false
    private val handedOut = mutableListOf<ByteArray>()
    private var clock = 1_000L

    private lateinit var repo: EntryRepository

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        open = StoredDatabase.open(context, dbKey.copyOf(), name)
        repo =
            EntryRepository(
                dao = open.db.entryDao(),
                fieldKeyCopy = { if (locked) null else fieldKey.copyOf().also { handedOut += it } },
                now = { clock },
                crypto = Dispatchers.Default,
            )
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(name)
    }

    private val fields = EntryFields("GitHub", "github.com", "dev.budi")

    @Test
    fun createWritesVersionOneAndDecrypts() =
        runBlocking {
            val id = repo.create(fields, "k7#Qm2vX!pL9".toCharArray())
            val versions = open.db.entryDao().versionsOf(id)
            assertEquals(1, versions.single().versionNo)
            assertArrayEquals("k7#Qm2vX!pL9".toCharArray(), repo.decryptCurrent(id))
            val info = repo.currentInfo(id)!!
            assertEquals(fields, info.fields)
            assertEquals(1, info.versionNo)
            assertEquals(1_000L, info.changedAt)
        }

    @Test
    fun editAppendsVersionsAndNeverTouchesOldOnes() =
        runBlocking {
            val id = repo.create(fields, "first".toCharArray())
            val v1 =
                open.db
                    .entryDao()
                    .versionsOf(id)
                    .single()
            clock = 2_000
            assertEquals(2, repo.newVersion(id, fields.copy(title = "GitHub kerja"), "second".toCharArray()))
            clock = 3_000
            assertEquals(3, repo.newVersion(id, fields, "third".toCharArray()))

            val versions = open.db.entryDao().versionsOf(id)
            assertEquals(listOf(1, 2, 3), versions.map { it.versionNo })
            val v1After = versions.first()
            assertEquals(v1.id, v1After.id)
            assertEquals(v1.title, v1After.title)
            assertEquals(v1.createdAt, v1After.createdAt)
            assertArrayEquals(v1.passwordCt, v1After.passwordCt)
            assertArrayEquals(v1.passwordNonce, v1After.passwordNonce)

            assertArrayEquals("third".toCharArray(), repo.decryptCurrent(id))
            assertEquals(3_000L, repo.currentInfo(id)!!.changedAt)
            // Each version id is unique and random.
            assertEquals(3, versions.map { it.id }.toSet().size)
        }

    @Test
    fun rowsHaveNoPasswordAndFollowTheCurrentVersion() =
        runBlocking {
            val id = repo.create(fields, "pw".toCharArray())
            repo.newVersion(id, fields.copy(username = null), "pw2".toCharArray())
            val row = repo.observeRows().first().single()
            assertEquals(id, row.id)
            assertEquals("GitHub", row.title)
            assertNull(row.username)
            // The projection type itself has no password column.
            val columns = row.javaClass.declaredFields.map { it.name.lowercase() }
            assertTrue(columns.none { "password" in it || "nonce" in it || it.endsWith("ct") })
        }

    @Test
    fun newEntryGoesAboveEveryOtherInManualOrder() =
        runBlocking {
            val a = repo.create(fields, "a".toCharArray())
            val b = repo.create(fields.copy(title = "Bank"), "b".toCharArray())
            val c = repo.create(fields.copy(title = "Cloud"), "c".toCharArray())
            val byId = repo.observeRows().first().associate { it.id to it.sortIndex }
            assertTrue(byId.getValue(c) < byId.getValue(b))
            assertTrue(byId.getValue(b) < byId.getValue(a))
        }

    @Test
    fun ciphertextMovedToAnotherEntryIsRejected() =
        runBlocking<Unit> {
            val a = repo.create(fields, "alpha".toCharArray())
            val b = repo.create(fields, "bravo".toCharArray())
            val va =
                open.db
                    .entryDao()
                    .versionsOf(a)
                    .single()
            val sql = open.db.openHelper.writableDatabase
            sql.execSQL(
                "UPDATE entry_versions SET password_ct = ?, password_nonce = ? WHERE entry_id = ?",
                arrayOf<Any?>(va.passwordCt, va.passwordNonce, b),
            )
            assertThrows(AuthenticationFailedException::class.java) { runBlocking { repo.decryptCurrent(b) } }
        }

    @Test
    fun lockedVaultCannotEncryptOrDecrypt() =
        runBlocking {
            val id = repo.create(fields, "pw".toCharArray())
            locked = true
            assertThrows(VaultLockedException::class.java) { runBlocking { repo.decryptCurrent(id) } }
            assertThrows(VaultLockedException::class.java) {
                runBlocking { repo.create(fields, "pw".toCharArray()) }
            }
            assertEquals(
                1,
                open.db
                    .entryDao()
                    .versionsOf(id)
                    .size,
            )
        }

    @Test
    fun everyFieldKeyCopyIsWipedAfterUse() =
        runBlocking {
            val id = repo.create(fields, "pw".toCharArray())
            repo.newVersion(id, fields, "pw2".toCharArray())
            repo.decryptCurrent(id)
            assertEquals(3, handedOut.size)
            assertTrue(handedOut.all { copy -> copy.all { it == 0.toByte() } })
        }

    @Test
    fun missingOrDeletedEntryHasNoCurrentVersion() =
        runBlocking {
            assertNull(repo.decryptCurrent("missing"))
            val id = repo.create(fields, "pw".toCharArray())
            open.db.openHelper.writableDatabase
                .execSQL("UPDATE entries SET deleted_at = 5 WHERE id = ?", arrayOf<Any?>(id))
            assertNull(repo.currentInfo(id))
            assertNull(repo.decryptCurrent(id))
            assertThrows(IllegalStateException::class.java) {
                runBlocking { repo.newVersion(id, fields, "pw".toCharArray()) }
            }
            // The failed append left nothing behind.
            assertEquals(
                1,
                open.db
                    .entryDao()
                    .versionsOf(id)
                    .size,
            )
        }

    /** Task 21.1: listing rows never takes fieldKey, so no password is decrypted for the list (REQ-11.4, REQ-NF.6). */
    @Test
    fun listRowsNeverTouchTheFieldKey() =
        runBlocking<Unit> {
            repo.create(fields, "k7#Qm2vX!pL9".toCharArray())
            repo.create(EntryFields("Bank", null, null), "x".toCharArray())
            val keysBefore = handedOut.size

            val rows = repo.observeRows().first()

            assertEquals(2, rows.size)
            assertEquals(keysBefore, handedOut.size)
        }
}
