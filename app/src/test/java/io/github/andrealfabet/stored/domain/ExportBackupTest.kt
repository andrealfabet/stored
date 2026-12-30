package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.data.backup.BackupContainer
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupHeader
import io.github.andrealfabet.stored.data.backup.FakeDocumentAccess
import io.github.andrealfabet.stored.data.backup.HeaderRead
import io.github.andrealfabet.stored.data.backup.PayloadCodec
import io.github.andrealfabet.stored.security.RecordingPerfTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Task 29.1: writing a backup to a chosen document (REQ-26.7, REQ-26.8, REQ-26.11, REQ-27.6, REQ-27.7, REQ-31.3). */
class ExportBackupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val store = FakeEntryVersions()
    private val docs = FakeDocumentAccess()
    private val container = BackupContainer()
    private val uri = "content://docs/stored-backup-2026-12-23.stored"
    private var exported: List<BackupEntry> = emptyList()

    /** [store], remembering what it exported so the test can check it was wiped. */
    private val watched =
        object : EntryVersions by store {
            override suspend fun exportAll() = store.exportAll().also { exported = it }
        }

    private val tempDir by lazy { tmp.newFolder("backup") }

    private val settings =
        ExportSettings(
            params = { Argon2Params(8 * 1024, 1, 1) },
            sortMode = { SortMode.MANUAL },
            appVersion = "0.4.0",
            now = { 1_766_400_000_000L },
        )

    private fun export() = ExportBackup(watched, docs, tempDir, settings, container, Dispatchers.Unconfined)

    private suspend fun seed(): String {
        val id = store.create(EntryFields("GitHub", "github.com", "budi-dev"), "one".toCharArray())
        store.newVersion(id, EntryFields("GitHub", null, "dev.budi"), "pässwörd 🔑".toCharArray())
        store.create(EntryFields("Bank", null, null), "Zr4!wq8Tn#2c".toCharArray())
        // What the system picker leaves at the chosen location: an empty document.
        docs.documents[uri] = ByteArray(0)
        return id
    }

    private fun password() = PASSWORD.toCharArray()

    private fun assertNothingLeft() {
        assertTrue("document deleted", uri in docs.deleted)
        assertNull(docs.documents[uri])
        assertTrue("temporary file gone", tempDir.list().orEmpty().isEmpty())
    }

    @Test
    fun exportIsOneSectionWithItsArgon2idWorkInSectionsOfTheirOwn() =
        runTest {
            seed()
            val trace = RecordingPerfTrace()
            val traced =
                ExportSettings(settings.params, settings.sortMode, settings.appVersion, settings.now, trace)
            ExportBackup(watched, docs, tempDir, traced, container, Dispatchers.Unconfined)(uri, password())
            // Task 30.4 (REQ-NF.12): the time outside Argon2id is the outer section minus the two inner ones.
            assertEquals(
                listOf(
                    "begin ${BackupTraces.EXPORT}",
                    "begin ${BackupTraces.EXPORT_CALIBRATE}",
                    "end ${BackupTraces.EXPORT_CALIBRATE}",
                    "begin ${BackupTraces.EXPORT_ARGON2}",
                    "end ${BackupTraces.EXPORT_ARGON2}",
                    "end ${BackupTraces.EXPORT}",
                ),
                trace.events,
            )
        }

    @Test
    fun savedFileOpensWithThePasswordAndHoldsTheVault() =
        runTest {
            seed()
            assertEquals(ExportResult.Saved, export()(uri, password()))

            val file = checkNotNull(docs.documents[uri])
            val header = (BackupHeader.read(file, file.size.toLong()) as HeaderRead.Ok).header
            val payload = PayloadCodec.decode(container.open(file, container.passwordKey(password(), header)))
            assertEquals(1_766_400_000_000L, payload.createdAt)
            assertEquals("0.4.0", payload.appVersion)
            assertEquals(SortMode.MANUAL, payload.sortMode)
            assertEquals(listOf(2, 1), payload.entries.map { it.versions.size })
            assertEquals("pässwörd 🔑", String(payload.entries[0].versions[1].password))
            assertFalse(uri in docs.deleted)
            assertTrue(tempDir.list().orEmpty().isEmpty())
        }

    @Test
    fun passwordAndExportedPasswordsAreWiped() =
        runTest {
            seed()
            val typed = password()
            export()(uri, typed)
            assertTrue(typed.all { it == '\u0000' })
            assertTrue(exported.isNotEmpty())
            assertTrue(exported.flatMap { it.versions }.all { v -> v.password.all { it == 0.toByte() } })
        }

    @Test
    fun failedWriteLeavesNothing() =
        runTest {
            seed()
            docs.failWrite = true
            assertEquals(ExportResult.Failed, export()(uri, password()))
            assertNothingLeft()
        }

    @Test
    fun failedReadBackLeavesNothing() =
        runTest {
            seed()
            docs.failRead = true
            assertEquals(ExportResult.Failed, export()(uri, password()))
            assertNothingLeft()
        }

    @Test
    fun differentBytesOnReadBackLeaveNothing() =
        runTest {
            seed()
            docs.corruptOnRead = true
            assertEquals(ExportResult.Failed, export()(uri, password()))
            assertNothingLeft()
        }

    @Test
    fun unreadablePasswordWritesNothing() =
        runTest {
            val id = seed()
            store.tamperedVersions += id to 2
            val typed = password()
            assertEquals(ExportResult.Unreadable, export()(uri, typed))
            assertNothingLeft()
            assertTrue(typed.all { it == '\u0000' })
        }

    @Test
    fun lockedVaultFailsAndLeavesNothing() =
        runTest {
            seed()
            store.locked = true
            assertEquals(ExportResult.Failed, export()(uri, password()))
            assertNothingLeft()
        }

    @Test
    fun cancellingWhileWritingDeletesTheDocument() =
        runTest {
            seed()
            var result: ExportResult? = null
            val job = launch { result = export()(uri, password()) }
            docs.onWrite = { job.cancel() }
            job.join()
            assertTrue(job.isCancelled)
            assertNull(result)
            assertNothingLeft()
        }

    private companion object {
        const val PASSWORD = "backup-rahasia-2026"
    }
}
