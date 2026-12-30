package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.FakeDocumentAccess
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import io.github.andrealfabet.stored.domain.ExportBackup
import io.github.andrealfabet.stored.domain.ExportResult
import io.github.andrealfabet.stored.domain.ExportSettings
import io.github.andrealfabet.stored.domain.ImportBackup
import io.github.andrealfabet.stored.domain.ImportResult
import io.github.andrealfabet.stored.domain.OpenBackup
import io.github.andrealfabet.stored.domain.OpenResult
import io.github.andrealfabet.stored.domain.Snapshots
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.domain.SortPreference
import io.github.andrealfabet.stored.domain.UndoImport
import io.github.andrealfabet.stored.domain.UndoResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Task 30.1 against Room + SQLCipher: a backup written by [ExportBackup] and imported again gives the same vault,
 * ids, versions, times, passwords, order and sort mode included (REQ-29.4, REQ-29.6, REQ-NF.14); undo brings the
 * vault from before the import back (REQ-30.3).
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-backup-roundtrip-test.db"
    private val folder = File(context.cacheDir, "roundtrip-test")

    private lateinit var open: OpenDatabase
    private lateinit var repo: EntryRepository
    private val docs = FakeDocumentAccess()
    private var sortMode = SortMode.MANUAL
    private var clock = 1_000L
    private val order = SortPreference(current = { sortMode }, set = { sortMode = it })

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        folder.deleteRecursively()
        open = StoredDatabase.open(context, ByteArray(32) { 4 }, name)
        val fieldKey = { ByteArray(32) { 6 } }
        repo = EntryRepository(open.db.entryDao(), fieldKey, now = { clock++ }, crypto = Dispatchers.Default)
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private val snapshots by lazy { Snapshots(SnapshotStore(File(folder, "vault")), { ByteArray(32) { 8 } }) }

    private fun export() =
        ExportBackup(
            repo,
            docs,
            File(folder, "backup"),
            ExportSettings(params = { Argon2Params(8 * 1024, 1, 1) }, sortMode = { sortMode }, appVersion = "0.4.0"),
        )

    @Test
    fun backupThenImportGivesTheSameVault() =
        runBlocking {
            val github = repo.create(EntryFields("GitHub", "github.com", "budi-dev"), "one".toCharArray())
            repo.newVersion(github, EntryFields("GitHub", null, "dev.budi"), "pässwörd 🔑".toCharArray(), "restored:1")
            val bank = repo.create(EntryFields("Bank", null, null), "Zr4!wq8Tn#2c".toCharArray())
            repo.applyManualOrder(listOf(bank, github))
            val original = repo.exportAll()

            docs.documents[URI] = ByteArray(0)
            assertEquals(ExportResult.Saved, export()(URI, PASSWORD.toCharArray()))

            // The vault changes after the backup: a new entry, an edit, another order.
            repo.create(EntryFields("Mail", null, null), "m41l".toCharArray())
            repo.newVersion(bank, EntryFields("Bank Baru", null, null), "baru".toCharArray())
            sortMode = SortMode.AZ
            val beforeImport = repo.exportAll()

            val opened = OpenBackup(docs).open(URI, PASSWORD.toCharArray()) as OpenResult.Opened
            assertEquals(2, opened.backup.entries)
            assertEquals(3, opened.backup.versions)
            assertEquals(ImportResult.Imported, ImportBackup(repo, snapshots, order, "0.4.0").apply(opened.backup))

            assertSameVault(original, repo.exportAll())
            assertEquals(SortMode.MANUAL, sortMode)
            assertArrayEquals("pässwörd 🔑".toCharArray(), repo.decryptCurrent(github))

            // Undo puts the vault from just before the import back.
            assertEquals(UndoResult.Undone, UndoImport(repo, snapshots, order)())
            assertSameVault(beforeImport, repo.exportAll())
            assertEquals(SortMode.AZ, sortMode)
        }

    private fun assertSameVault(
        expected: List<BackupEntry>,
        actual: List<BackupEntry>,
    ) {
        assertEquals(expected.map { it.id }, actual.map { it.id })
        assertEquals(expected.map { it.sortIndex }, actual.map { it.sortIndex })
        assertEquals(expected.map { it.createdAt }, actual.map { it.createdAt })
        for ((e, a) in expected.zip(actual)) {
            assertEquals(e.versions.map { it.id }, a.versions.map { it.id })
            assertEquals(e.versions.map { it.versionNo }, a.versions.map { it.versionNo })
            assertEquals(e.versions.map { it.createdAt }, a.versions.map { it.createdAt })
            assertEquals(e.versions.map { it.fields }, a.versions.map { it.fields })
            assertEquals(e.versions.map { it.changeNote }, a.versions.map { it.changeNote })
            for ((ev, av) in e.versions.zip(a.versions)) assertArrayEquals(ev.password, av.password)
        }
    }

    private companion object {
        const val URI = "content://docs/stored-backup-2026-12-23.stored"
        const val PASSWORD = "backup-rahasia-2026"
    }
}
