package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.crypto.EntryCipher
import io.github.andrealfabet.stored.crypto.SealedBox
import io.github.andrealfabet.stored.data.dao.VersionProjection
import io.github.andrealfabet.stored.domain.RestoreResult
import io.github.andrealfabet.stored.domain.RestoreVersion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tasks 24.1 to 24.4 against Room + SQLCipher: history queries, password changes, Pulihkan (REQ-22.3 to REQ-24.8). */
@RunWith(AndroidJUnit4::class)
class EntryHistoryDataTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-entry-history-test.db"
    private val dbKey = ByteArray(32) { (it * 5 + 1).toByte() }
    private val fieldKey = ByteArray(32) { (it * 3 + 7).toByte() }

    private lateinit var open: OpenDatabase
    private var clock = 1_000L
    private var keyCopies = 0
    private lateinit var repo: EntryRepository

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        open = StoredDatabase.open(context, dbKey.copyOf(), name)
        repo =
            EntryRepository(
                dao = open.db.entryDao(),
                fieldKeyCopy = {
                    keyCopies++
                    fieldKey.copyOf()
                },
                now = { clock++ },
                crypto = Dispatchers.Default,
            )
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(name)
    }

    /** An entry with three versions: v1 password "one", v2 username changed, v3 password "three". */
    private suspend fun threeVersions(): String {
        val id = repo.create(EntryFields("GitHub", "github.com", "budi-dev"), "one".toCharArray())
        repo.newVersion(id, EntryFields("GitHub", "github.com", "dev.budi"), "one".toCharArray())
        repo.newVersion(id, EntryFields("GitHub", "github.com", "dev.budi"), "three".toCharArray())
        return id
    }

    @Test
    fun historyProjectionHasNoPasswordColumns() {
        val fields = VersionProjection::class.java.declaredFields + VersionInfo::class.java.declaredFields
        val names = fields.map { it.name }
        assertTrue(names.none { it.contains("password", ignoreCase = true) || it.endsWith("Ct") })
    }

    @Test
    fun versionsComeNewestFirstWithTheirFields() =
        runBlocking {
            val id = threeVersions()
            val versions = repo.observeVersions(id).first()
            assertEquals(listOf(3, 2, 1), versions.map { it.versionNo })
            assertEquals(listOf("dev.budi", "dev.budi", "budi-dev"), versions.map { it.fields.username })
            assertTrue(versions.zipWithNext().all { (newer, older) -> newer.createdAt > older.createdAt })
            assertTrue(versions.all { it.changeNote == null })
        }

    @Test
    fun observeVersionsEmitsAgainAfterANewVersion() =
        runBlocking {
            val id = threeVersions()
            val firstSeen = CompletableDeferred<Unit>()
            val emissions =
                async(Dispatchers.Default) {
                    withTimeout(5_000) {
                        repo
                            .observeVersions(id)
                            .onEach { firstSeen.complete(Unit) }
                            .take(2)
                            .toList()
                    }
                }
            firstSeen.await()
            repo.newVersion(id, EntryFields("GitHub", null, null), "four".toCharArray(), changeNote = "restored:1")
            val (before, after) = emissions.await()
            assertEquals(3, before.size)
            assertEquals(listOf(4, 3, 2, 1), after.map { it.versionNo })
            assertEquals("restored:1", after.first().changeNote)
        }

    @Test
    fun deletedEntryHasNoVersionsToShow() =
        runBlocking {
            val id = threeVersions()
            repo.softDelete(listOf(id))
            assertTrue(repo.observeVersions(id).first().isEmpty())
            repo.restore(listOf(id))
            assertEquals(3, repo.observeVersions(id).first().size)
        }

    @Test
    fun decryptVersionReadsTheRightVersion() =
        runBlocking {
            val id = threeVersions()
            assertArrayEquals("one".toCharArray(), repo.decryptVersion(id, 1))
            assertArrayEquals("one".toCharArray(), repo.decryptVersion(id, 2))
            assertArrayEquals("three".toCharArray(), repo.decryptVersion(id, 3))
            assertNull(repo.decryptVersion(id, 4))
            assertNull(repo.decryptVersion("no-such-entry", 1))
        }

    @Test
    fun versionByNumber() =
        runBlocking {
            val id = threeVersions()
            val v2 = repo.version(id, 2)!!
            assertEquals(EntryFields("GitHub", "github.com", "dev.budi"), v2.fields)
            assertNull(repo.version(id, 9))
            // Another entry's versions are not reachable through this id.
            val other = repo.create(EntryFields("Bank", null, null), "x".toCharArray())
            assertEquals("Bank", repo.version(other, 1)!!.fields.title)
            assertEquals("GitHub", repo.version(id, 1)!!.fields.title)
        }

    @Test
    fun changeNoteIsStoredAndSpec2CallersWriteNull() =
        runBlocking {
            val id = repo.create(EntryFields("GitHub", null, null), "one".toCharArray())
            repo.newVersion(id, EntryFields("GitHub", null, "x"), "two".toCharArray())
            repo.newVersion(id, EntryFields("GitHub", null, null), "one".toCharArray(), changeNote = "restored:1")
            val notes =
                open.db
                    .entryDao()
                    .versionsOf(id)
                    .map { it.changeNote }
            assertEquals(listOf(null, null, "restored:1"), notes)
        }

    @Test
    fun passwordChangesComparesEachVersionWithTheOneBefore() =
        runBlocking {
            val id = threeVersions()
            // v4 goes back to the password of v1: still a change from v3.
            repo.newVersion(id, EntryFields("GitHub", "github.com", "dev.budi"), "one".toCharArray())
            keyCopies = 0
            val states = repo.passwordChanges(id)
            val same = PasswordState.Same
            val changed = PasswordState.Changed
            assertEquals(mapOf(1 to same, 2 to same, 3 to changed, 4 to changed), states)
            // One fieldKey copy for the whole history (ADR-20).
            assertEquals(1, keyCopies)
        }

    @Test
    fun tamperedVersionIsUnreadableAndTheNextComparesWithTheLastReadable() =
        runBlocking {
            val id = threeVersions()
            // Move version 1's ciphertext onto version 2: the AAD no longer matches.
            val rows = open.db.entryDao().versionsOf(id)
            open.db.openHelper.writableDatabase.execSQL(
                "UPDATE entry_versions SET password_ct = ?, password_nonce = ? WHERE id = ?",
                arrayOf<Any?>(rows[0].passwordCt, rows[0].passwordNonce, rows[1].id),
            )
            val states = repo.passwordChanges(id)
            // v3 ("three") is compared with v1 ("one").
            assertEquals(
                mapOf(1 to PasswordState.Same, 2 to PasswordState.Unreadable, 3 to PasswordState.Changed),
                states,
            )
        }

    @Test
    fun passwordChangesOfAnUnknownEntryIsEmpty() =
        runBlocking {
            keyCopies = 0
            assertEquals(emptyMap<Int, PasswordState>(), repo.passwordChanges("no-such-entry"))
            assertEquals(0, keyCopies)
        }

    @Test
    fun lockedVaultCannotComparePasswords() {
        val id = runBlocking { threeVersions() }
        val lockedRepo = EntryRepository(open.db.entryDao(), fieldKeyCopy = { null }, crypto = Dispatchers.Default)
        assertThrows(VaultLockedException::class.java) { runBlocking { lockedRepo.passwordChanges(id) } }
    }

    @Test
    fun restoreEncryptsAgainForTheNewVersionAndLeavesOldOnesAlone() =
        runBlocking {
            val id = threeVersions()
            val dao = open.db.entryDao()
            val before = dao.versionsOf(id)

            assertEquals(RestoreResult.Restored(from = 1, newVersionNo = 4), RestoreVersion(repo)(id, 1))

            val after = dao.versionsOf(id)
            // Versions 1 to 3 are unchanged, byte for byte (REQ-24.7, REQ-20.3).
            before.zip(after.take(3)).forEach { (old, now) ->
                assertEquals(old.id, now.id)
                assertEquals(old.title, now.title)
                assertEquals(old.username, now.username)
                assertArrayEquals(old.passwordCt, now.passwordCt)
                assertArrayEquals(old.passwordNonce, now.passwordNonce)
                assertEquals(old.createdAt, now.createdAt)
            }
            val restored = after[3]
            val v1 = after[0]
            assertEquals("budi-dev", restored.username)
            assertEquals("restored:1", restored.changeNote)
            // New ciphertext and nonce, not a copy of version 1's (REQ-24.3).
            assertFalse(restored.passwordCt.contentEquals(v1.passwordCt))
            assertFalse(restored.passwordNonce.contentEquals(v1.passwordNonce))
            // It opens with the new version's AAD only.
            val box = SealedBox(restored.passwordNonce, restored.passwordCt)
            assertArrayEquals("one".toCharArray(), EntryCipher().open(fieldKey.copyOf(), id, restored.id, box))
            assertThrows(AuthenticationFailedException::class.java) {
                EntryCipher().open(fieldKey.copyOf(), id, v1.id, box)
            }
            // It is the current version, and "Terakhir diubah" uses its time (REQ-24.8).
            assertEquals(restored.id, dao.currentVersion(id)!!.id)
            assertArrayEquals("one".toCharArray(), repo.decryptCurrent(id))
            assertEquals(
                restored.createdAt,
                repo
                    .observeRows()
                    .first()
                    .single { it.id == id }
                    .changedAt,
            )
        }

    @Test
    fun restoringTheCurrentContentWritesNothing() =
        runBlocking {
            val id = threeVersions()
            val count =
                open.db
                    .entryDao()
                    .versionsOf(id)
                    .size
            assertEquals(RestoreResult.Unchanged(3), RestoreVersion(repo)(id, 3))
            assertEquals(
                count,
                open.db
                    .entryDao()
                    .versionsOf(id)
                    .size,
            )
        }
}
