package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.data.backup.BackupContainer
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupHeader
import io.github.andrealfabet.stored.data.backup.BackupKdf
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.data.backup.FakeDocumentAccess
import io.github.andrealfabet.stored.data.backup.HeaderRead
import io.github.andrealfabet.stored.data.backup.PayloadCodec
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import io.github.andrealfabet.stored.security.RecordingPerfTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer

/**
 * Task 30.1: opening a backup, applying it and undoing it (REQ-28.2, REQ-28.4 to REQ-28.7, REQ-29.3 to REQ-29.6,
 * REQ-30.3, REQ-30.6).
 */
class ImportBackupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val store = FakeEntryVersions()
    private val docs = FakeDocumentAccess()
    private val container = BackupContainer()
    private val cheap = Argon2Params(8 * 1024, 1, 1)
    private val snapshotKey = ByteArray(32) { 7 }
    private var locked = false
    private var sortMode = SortMode.AZ
    private val events = mutableListOf<String>()

    private val snapshotStore by lazy { SnapshotStore(File(tmp.root, "vault")) }
    private val snapshots by lazy {
        Snapshots(snapshotStore, { if (locked) null else snapshotKey.copyOf() }, container)
    }
    private val order = SortPreference(current = { sortMode }, set = { sortMode = it })

    /** [store], recording the order of the writes that matter. */
    private val watched =
        object : EntryVersions by store {
            override suspend fun replaceAll(entries: List<BackupEntry>) {
                events += "replaceAll"
                store.replaceAll(entries)
            }
        }

    private val open = OpenBackup(docs, container, Dispatchers.Unconfined)
    private val import by lazy { ImportBackup(watched, snapshots, order, "0.4.0", { 99L }, Dispatchers.Unconfined) }
    private val undo by lazy { UndoImport(watched, snapshots, order, Dispatchers.Unconfined) }

    private fun backupPayload() =
        BackupPayload(
            1_766_400_000_000L,
            "0.4.0",
            SortMode.MANUAL,
            listOf(
                BackupEntry(
                    "b1",
                    10,
                    4,
                    listOf(
                        BackupVersion("b1-v1", 1, 10, EntryFields("Mail", null, "budi"), "m41l".toByteArray(), null),
                        BackupVersion("b1-v2", 2, 11, MAIL, "m41l-2".toByteArray(), null),
                    ),
                ),
            ),
        )

    /** A `.stored` file at [uri] with [payload] under [PASSWORD]. */
    private fun putBackup(
        uri: String = URI,
        payload: BackupPayload = backupPayload(),
    ) {
        val header = container.newHeader(cheap)
        val key = container.passwordKey(PASSWORD.toCharArray(), header)
        docs.documents[uri] = container.seal(PayloadCodec.encode(payload), header, key)
        docs.names[uri] = "stored-backup-2026-12-01.stored"
    }

    private suspend fun seedVault(): String {
        val id = store.create(EntryFields("GitHub", "github.com", "dev.budi"), "one".toCharArray())
        store.newVersion(id, EntryFields("GitHub", null, "dev.budi"), "two".toCharArray())
        return id
    }

    private suspend fun opened(): OpenedBackup = (open.open(URI, PASSWORD.toCharArray()) as OpenResult.Opened).backup

    private fun titles() = store.versions.values.map { it.last().fields.title }

    @Test
    fun openIsOneSectionWithItsArgon2idInASectionOfItsOwn() =
        runTest {
            putBackup()
            val trace = RecordingPerfTrace()
            val traced = OpenBackup(docs, container, Dispatchers.Unconfined, trace)
            (traced.open(URI, PASSWORD.toCharArray()) as OpenResult.Opened).backup.wipe()
            // Task 30.4 (REQ-NF.12).
            assertEquals(
                listOf(
                    "begin ${BackupTraces.OPEN}",
                    "begin ${BackupTraces.OPEN_ARGON2}",
                    "end ${BackupTraces.OPEN_ARGON2}",
                    "end ${BackupTraces.OPEN}",
                ),
                trace.events,
            )
        }

    @Test
    fun headerChecksNameEveryKindOfFile() =
        runTest {
            docs.documents["content://x/photo.jpg"] = ByteArray(200) { it.toByte() }
            assertEquals(HeaderCheck.NotStored, open.readHeader("content://x/photo.jpg"))

            putBackup()
            val good = checkNotNull(docs.documents[URI])
            val ok = open.readHeader(URI) as HeaderCheck.Ok
            assertEquals("stored-backup-2026-12-01.stored", ok.file.name)
            assertEquals(good.size.toLong(), ok.file.size)

            docs.documents[URI] = good.copyOf().also { ByteBuffer.wrap(it).putShort(4, 2) }
            assertEquals(HeaderCheck.Unsupported, open.readHeader(URI))

            docs.documents[URI] = good.copyOf().also { ByteBuffer.wrap(it).putInt(11, 99) }
            assertEquals(HeaderCheck.Unsafe, open.readHeader(URI))

            docs.documents[URI] = good.copyOf(30)
            assertEquals(HeaderCheck.Unsafe, open.readHeader(URI))

            docs.failRead = true
            assertEquals(HeaderCheck.Unsafe, open.readHeader(URI))
        }

    @Test
    fun aSnapshotFileFromOutsideIsNotSupported() =
        runTest {
            val plain = PayloadCodec.encode(backupPayload())
            docs.documents[URI] = container.seal(plain, container.newHeader(null), snapshotKey)
            docs.names[URI] = "snapshot.stored"
            assertEquals(HeaderCheck.Unsupported, open.readHeader(URI))
            assertEquals(OpenResult.Unsafe, open.open(URI, PASSWORD.toCharArray()))
        }

    @Test
    fun openGivesTheSummaryAndWipesThePassword() =
        runTest {
            putBackup()
            val typed = PASSWORD.toCharArray()
            val backup = (open.open(URI, typed) as OpenResult.Opened).backup
            assertTrue(typed.all { it == '\u0000' })
            assertEquals(1_766_400_000_000L, backup.createdAt)
            assertEquals(1, backup.entries)
            assertEquals(2, backup.versions)
        }

    @Test
    fun wrongPasswordCanBeRetried() =
        runTest {
            putBackup()
            val wrong = "salah-ketik-123".toCharArray()
            assertEquals(OpenResult.WrongPassword, open.open(URI, wrong))
            assertTrue(wrong.all { it == '\u0000' })
            assertEquals(OpenResult.WrongPassword, open.open(URI, "salah-lagi-1234".toCharArray()))
            assertTrue(open.open(URI, PASSWORD.toCharArray()) is OpenResult.Opened)
        }

    @Test
    fun invalidContentBehindTheRightPasswordIsCorrupt() =
        runTest {
            // A version 2 without a version 1: decrypts fine, breaks REQ-28.6.
            val bad =
                backupPayload().let { p ->
                    val onlyV2 = BackupEntry("b1", 1, 0, p.entries[0].versions.drop(1))
                    BackupPayload(p.createdAt, p.appVersion, p.sortMode, listOf(onlyV2))
                }
            putBackup(payload = bad)
            assertEquals(OpenResult.Corrupt, open.open(URI, PASSWORD.toCharArray()))
        }

    @Test
    fun openingChangesNothing() =
        runTest {
            seedVault()
            putBackup()
            val before = titles()
            opened()
            open.open(URI, "salah-ketik-123".toCharArray())
            assertEquals(before, titles())
            assertEquals(SortMode.AZ, sortMode)
            assertNull(snapshotStore.read())
            assertEquals(0, events.size)
        }

    @Test
    fun importSnapshotsFirstThenReplacesAndAppliesTheOrder() =
        runTest {
            seedVault()
            putBackup()
            val backup = opened()

            assertEquals(ImportResult.Imported, import.apply(backup))
            assertEquals(listOf("Mail"), titles())
            assertEquals(SortMode.MANUAL, sortMode)
            assertTrue(
                "payload wiped",
                backup.payload.entries
                    .flatMap { it.versions }
                    .all { v -> v.password.all { it == 0.toByte() } },
            )

            // The snapshot holds the vault as it was, and was written before the replacement.
            val sealed = assertNotNullSnapshot()
            val snapshot = PayloadCodec.decode(container.open(sealed, snapshotKey))
            assertEquals(
                listOf("GitHub"),
                snapshot.entries.map {
                    it.versions
                        .last()
                        .fields.title
                },
            )
            assertEquals(SortMode.AZ, snapshot.sortMode)
            assertEquals(99L, snapshot.createdAt)
            assertEquals(listOf("replaceAll"), events)
        }

    @Test
    fun noSnapshotMeansNoChange() =
        runTest {
            seedVault()
            putBackup()
            val backup = opened()
            locked = true
            assertEquals(ImportResult.SnapshotFailed, import.apply(backup))
            assertEquals(listOf("GitHub"), titles())
            assertEquals(SortMode.AZ, sortMode)
            assertTrue(events.isEmpty())
            assertTrue(
                backup.payload.entries
                    .flatMap { it.versions }
                    .all { v -> v.password.all { it == 0.toByte() } },
            )
        }

    @Test
    fun unreadableCurrentVaultMeansNoSnapshotAndNoChange() =
        runTest {
            val id = seedVault()
            store.tamperedVersions += id to 1
            putBackup()
            assertEquals(ImportResult.SnapshotFailed, import.apply(opened()))
            assertEquals(listOf("GitHub"), titles())
            assertNull(snapshotStore.read())
        }

    @Test
    fun failedReplaceLeavesTheVaultAndKeepsTheOrder() =
        runTest {
            seedVault()
            putBackup()
            val backup = opened()
            val failing =
                object : EntryVersions by store {
                    override suspend fun replaceAll(entries: List<BackupEntry>) = error("disk full")
                }
            val result = ImportBackup(failing, snapshots, order, "0.4.0", { 99L }, Dispatchers.Unconfined).apply(backup)
            assertEquals(ImportResult.Failed, result)
            assertEquals(listOf("GitHub"), titles())
            assertEquals(SortMode.AZ, sortMode)
        }

    @Test
    fun undoBringsBackTheVaultAndDeletesTheSnapshot() =
        runTest {
            seedVault()
            putBackup()
            import.apply(opened())
            assertEquals(listOf("Mail"), titles())

            assertEquals(UndoResult.Undone, undo())
            assertEquals(listOf("GitHub"), titles())
            assertEquals(SortMode.AZ, sortMode)
            assertNull(snapshotStore.read())
            assertArrayEquals("two".toCharArray(), store.decryptCurrent(store.versions.keys.single()))
        }

    @Test
    fun brokenSnapshotChangesNothing() =
        runTest {
            seedVault()
            putBackup()
            import.apply(opened())
            val sealed = assertNotNullSnapshot()
            snapshotStore.write(sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })

            assertEquals(UndoResult.Unreadable, undo())
            assertEquals(listOf("Mail"), titles())
            assertNotNull(snapshotStore.read())
        }

    @Test
    fun missingSnapshotIsUnreadable() =
        runTest {
            assertEquals(UndoResult.Unreadable, undo())
        }

    @Test
    fun failedUndoKeepsTheSnapshot() =
        runTest {
            seedVault()
            putBackup()
            import.apply(opened())
            store.locked = true
            assertEquals(UndoResult.Failed, undo())
            assertNotNull(snapshotStore.read())
        }

    @Test
    fun snapshotHeaderIsTheVaultKeyKind() =
        runTest {
            seedVault()
            putBackup()
            import.apply(opened())
            val sealed = assertNotNullSnapshot()
            val header = (BackupHeader.read(sealed, sealed.size.toLong()) as HeaderRead.Ok).header
            assertEquals(BackupKdf.VaultKey, header.kdf)
        }

    private fun assertNotNullSnapshot(): ByteArray = checkNotNull(snapshotStore.read()) { "no snapshot" }

    private companion object {
        const val URI = "content://docs/stored-backup-2026-12-01.stored"
        const val PASSWORD = "backup-rahasia-2026"
        val MAIL = EntryFields("Mail", "mail.com", "budi")
    }
}
