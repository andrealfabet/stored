package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.data.entity.EntryVersionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

/**
 * Task 28.4 against Room + SQLCipher: export every live entry and replace the vault (REQ-26.9 to REQ-26.11,
 * REQ-29.4, REQ-29.5).
 */
@RunWith(AndroidJUnit4::class)
class EntryBackupDataTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-entry-backup-test.db"
    private val dbKey = ByteArray(32) { (it * 5 + 2).toByte() }
    private val fieldKey = ByteArray(32) { (it * 3 + 9).toByte() }

    private lateinit var open: OpenDatabase
    private var clock = 1_000L
    private lateinit var repo: EntryRepository

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        open = StoredDatabase.open(context, dbKey.copyOf(), name)
        repo = repository { fieldKey.copyOf() }
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(name)
    }

    private fun repository(key: () -> ByteArray?) =
        EntryRepository(open.db.entryDao(), key, now = { clock++ }, crypto = Dispatchers.Default)

    private val dao get() = open.db.entryDao()

    /**
     * GitHub with three versions (URL emptied in v2, restored note in v3), Bank with one, Mail with one; manual order
     * Mail, GitHub, Bank; plus Old, marked deleted. Returns the ids of GitHub, Bank, Mail and Old.
     */
    private fun seed(): List<String> =
        runBlocking {
            val github = repo.create(EntryFields("GitHub", "github.com", "budi-dev"), "one".toCharArray())
            repo.newVersion(github, EntryFields("GitHub", null, "budi-dev"), "pässwörd 🔑".toCharArray())
            repo.newVersion(github, EntryFields("GitHub", "github.com", null), "one".toCharArray(), "restored:1")
            val bank = repo.create(EntryFields("Bank", null, null), "Zr4!wq8Tn#2c".toCharArray())
            val mail = repo.create(EntryFields("Mail", "mail.com", "budi"), "m41l".toCharArray())
            val old = repo.create(EntryFields("Old", null, null), "old".toCharArray())
            repo.applyManualOrder(listOf(mail, github, bank, old))
            repo.softDelete(listOf(old))
            listOf(github, bank, mail, old)
        }

    private fun BackupVersion.passwordText() = String(password, Charsets.UTF_8)

    @Test
    fun exportHasEveryLiveEntryInManualOrderWithItsHistory() =
        runBlocking {
            val (github, bank, mail) = seed()
            val exported = repo.exportAll()
            assertEquals(listOf(mail, github, bank), exported.map { it.id })
            val versions = exported[1].versions
            assertEquals(listOf(1, 2, 3), versions.map { it.versionNo })
            assertEquals(listOf("one", "pässwörd 🔑", "one"), versions.map { it.passwordText() })
            assertNull(versions[1].fields.url)
            assertNull(versions[2].fields.username)
            assertEquals(listOf(null, null, "restored:1"), versions.map { it.changeNote })
            assertTrue(versions.zipWithNext().all { (a, b) -> a.createdAt < b.createdAt })
            assertEquals(listOf(0L, 1L, 2L), exported.map { it.sortIndex })
        }

    @Test
    fun replaceAllWritesTheSameVaultWithNewCiphertext() =
        runBlocking {
            val old = seed()[3]
            val before = repo.exportAll()
            val rowsBefore = dao.liveVault().second.associateBy { it.id }

            repo.replaceAll(before)

            val after = repo.exportAll()
            assertSameVault(before, after)
            // The entry marked deleted is gone for good, not only hidden.
            assertNull(dao.versionsOf(old).firstOrNull())
            assertEquals(3, dao.liveEntries().size)
            for (row in dao.liveVault().second) {
                val was = rowsBefore.getValue(row.id)
                assertFalse("new nonce", row.passwordNonce.contentEquals(was.passwordNonce))
                assertFalse("new ciphertext", row.passwordCt.contentEquals(was.passwordCt))
            }
            // Same ids, so the AAD still matches and the current version decrypts.
            val github = before[1]
            assertArrayEquals("one".toCharArray(), repo.decryptCurrent(github.id))
            assertEquals(github.versions.last().id, dao.currentVersion(github.id)?.id)
        }

    @Test
    fun replaceAllIntoAnotherVaultKeepsIdsTimesAndOrder() =
        runBlocking {
            seed()
            val exported = repo.exportAll()
            val versions = exported.sumOf { it.versions.size }
            repo.replaceAll(emptyList())
            assertTrue(dao.liveEntries().isEmpty())
            assertTrue(dao.liveVault().second.isEmpty())

            repo.replaceAll(exported)
            assertSameVault(exported, repo.exportAll())
            assertEquals(versions, dao.liveVault().second.size)
            assertEquals(exported.map { it.createdAt }, dao.liveEntries().map { it.createdAt })
        }

    @Test
    fun unreadablePasswordCancelsTheExport() =
        runBlocking {
            val (github) = seed()
            val rows = dao.versionsOf(github)
            // Move version 1's ciphertext onto version 2: the AAD no longer matches.
            open.db.openHelper.writableDatabase.execSQL(
                "UPDATE entry_versions SET password_ct = ?, password_nonce = ? WHERE id = ?",
                arrayOf<Any?>(rows[0].passwordCt, rows[0].passwordNonce, rows[1].id),
            )
            assertThrows(UnreadableEntryException::class.java) { runBlocking { repo.exportAll() } }
            Unit
        }

    @Test
    fun failedReplaceLeavesTheVaultUntouched() =
        runBlocking {
            seed()
            val before = snapshotRows()
            val exported = repo.exportAll()
            // Two entries sharing a version id: the insert fails half way through the transaction.
            val clash = exported[1].versions.first().id
            val broken =
                exported.mapIndexed { i, entry ->
                    if (i != 0) {
                        entry
                    } else {
                        val v = entry.versions.single()
                        BackupEntry(entry.id, entry.createdAt, entry.sortIndex, listOf(copyWithId(v, clash)))
                    }
                }
            val failure = runCatching { repo.replaceAll(broken) }
            assertTrue(failure.isFailure)
            assertRowsEqual(before, snapshotRows())
        }

    @Test
    fun lockedVaultCannotExportOrReplace() {
        val locked = repository { null }
        assertThrows(VaultLockedException::class.java) { runBlocking { locked.exportAll() } }
        val one =
            BackupEntry(
                "e",
                1,
                0,
                listOf(BackupVersion("v", 1, 1, EntryFields("T", null, null), "p".toByteArray(), null)),
            )
        assertThrows(VaultLockedException::class.java) { runBlocking { locked.replaceAll(listOf(one)) } }
    }

    private fun copyWithId(
        v: BackupVersion,
        id: String,
    ) = BackupVersion(id, v.versionNo, v.createdAt, v.fields, v.password.copyOf(), v.changeNote)

    /** Every row of both tables, deleted entries included. */
    private suspend fun snapshotRows(): Pair<List<Any>, List<EntryVersionEntity>> {
        val db = open.db.openHelper.readableDatabase
        val entries = mutableListOf<Any>()
        val sql = "SELECT id, current_version_id, sort_index, created_at, deleted_at FROM entries ORDER BY id"
        db.query(sql).use { c ->
            while (c.moveToNext()) {
                entries += (0 until c.columnCount).map { if (c.isNull(it)) null else c.getString(it) }
            }
        }
        val versions = dao.liveEntries().flatMap { dao.versionsOf(it.id) } + deletedVersions()
        return entries to versions.sortedBy { it.id }
    }

    private suspend fun deletedVersions(): List<EntryVersionEntity> {
        val db = open.db.openHelper.readableDatabase
        val ids = mutableListOf<String>()
        db.query("SELECT id FROM entries WHERE deleted_at IS NOT NULL").use { c ->
            while (c.moveToNext()) ids += c.getString(0)
        }
        return ids.flatMap { dao.versionsOf(it) }
    }

    private fun assertRowsEqual(
        expected: Pair<List<Any>, List<EntryVersionEntity>>,
        actual: Pair<List<Any>, List<EntryVersionEntity>>,
    ) {
        assertEquals(expected.first, actual.first)
        assertEquals(expected.second.size, actual.second.size)
        for ((e, a) in expected.second.zip(actual.second)) {
            assertEquals(
                listOf(e.id, e.entryId, e.versionNo, e.createdAt, e.changeNote),
                listOf(a.id, a.entryId, a.versionNo, a.createdAt, a.changeNote),
            )
            assertEquals(listOf(e.title, e.url, e.username), listOf(a.title, a.url, a.username))
            assertArrayEquals(e.passwordCt, a.passwordCt)
            assertArrayEquals(e.passwordNonce, a.passwordNonce)
        }
    }

    private fun assertSameVault(
        expected: List<BackupEntry>,
        actual: List<BackupEntry>,
    ) {
        assertEquals(expected.map { it.id }, actual.map { it.id })
        assertEquals(expected.map { it.sortIndex }, actual.map { it.sortIndex })
        assertEquals(expected.map { it.createdAt }, actual.map { it.createdAt })
        for ((e, a) in expected.zip(actual)) {
            assertEquals(e.versions.size, a.versions.size)
            for ((ev, av) in e.versions.zip(a.versions)) {
                assertEquals(ev.id, av.id)
                assertEquals(ev.versionNo, av.versionNo)
                assertEquals(ev.createdAt, av.createdAt)
                assertEquals(ev.fields, av.fields)
                assertEquals(ev.changeNote, av.changeNote)
                assertArrayEquals(ev.password, av.password)
            }
        }
    }
}
