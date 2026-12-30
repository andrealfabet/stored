package io.github.andrealfabet.stored.ui

import android.content.Context
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.OpenDatabase
import io.github.andrealfabet.stored.data.StoredDatabase
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.domain.Snapshots
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.editor.formatChangedAt
import io.github.andrealfabet.stored.ui.settings.UNDO_IMPORT_CONFIRM_TAG
import io.github.andrealfabet.stored.ui.settings.UNDO_IMPORT_ROW_TAG
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * Task 30.3 through the vault graph, over a real Room + SQLCipher database: "Batalkan import terakhir" in Settings,
 * the "Batalkan import?" dialog, and the list after "Kembalikan" (REQ-30.1 to REQ-30.3, REQ-30.6, REQ-31.7).
 * The vault holds "Bank" as if just imported; the snapshot holds "GitHub", the vault before that import.
 */
@RunWith(AndroidJUnit4::class)
class UndoImportNavTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = storedComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var open: OpenDatabase
    private lateinit var repo: EntryRepository
    private lateinit var vault: TestVault

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        open = StoredDatabase.open(context, ByteArray(32) { 9 }, DB_NAME)
        repo = EntryRepository(open.db.entryDao(), fieldKeyCopy = { ByteArray(32) { 3 } })
        vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("48291375".toCharArray())
            repo.create(EntryFields("Bank", null, "budi"), "b4nk".toCharArray())
        }
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(DB_NAME)
    }

    private fun show() {
        val services =
            VaultServices(
                vault.session,
                FakeBiometricGate(),
                vault.prefs,
                vault.listPrefs,
                clipboard = {},
                backup = BackupServices(snapshots = vault.snapshots),
            ) { repo }
        compose.setContent { StoredTheme { VaultNavHost(services) } }
        awaitText("Bank")
    }

    private fun saveSnapshot() {
        val github =
            BackupEntry(
                "github",
                5,
                0,
                listOf(BackupVersion("github-1", 1, 5, EntryFields("GitHub", null, "dev"), "gh".toByteArray(), null)),
            )
        Snapshots(vault.snapshots, vault.session::snapshotKeyCopy)
            .save(BackupPayload(5, "0.4.0", SortMode.AZ, listOf(github)))
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openSettings() {
        compose.onNodeWithContentDescription("Pengaturan").performClick()
        awaitText("Import backup")
    }

    private fun askUndo() {
        compose.onNodeWithTag(UNDO_IMPORT_ROW_TAG).performScrollTo().performClick()
        awaitText("Batalkan import?")
    }

    @Test
    fun noSnapshotNoRow() {
        show()
        openSettings()
        compose.onNodeWithText("Batalkan import terakhir").assertDoesNotExist()
    }

    @Test
    fun rowShowsTheSnapshotTimeAndTheDialogIsSecure() {
        saveSnapshot()
        show()
        openSettings()
        val since = formatChangedAt(checkNotNull(vault.snapshots.createdAt()))
        awaitText("Batalkan import terakhir")
        compose.onNodeWithText("Kembalikan vault ke kondisi sebelum import $since").assertExists()
        askUndo()
        compose
            .onNodeWithText(
                "Vault dikembalikan ke kondisi sebelum import $since. Semua perubahan sejak import itu akan hilang.",
            ).assertExists()
        assertEquals("REQ-30.2: FLAG_SECURE, Kembalikan filters overlays", 1, secureDialogWindows(true))
    }

    @Test
    fun batalChangesNothing() {
        saveSnapshot()
        show()
        openSettings()
        awaitText("Batalkan import terakhir")
        askUndo()
        compose.onNodeWithText("Batal").performClick()
        compose.onNodeWithText("Batalkan import?").assertDoesNotExist()
        compose.onNodeWithText("Batalkan import terakhir").assertExists()
        assertNotNull(vault.snapshots.createdAt())
        runBlocking { assertEquals(listOf("Bank"), titles()) }
    }

    @Test
    fun kembalikanBringsBackTheVaultBeforeTheImport() {
        saveSnapshot()
        show()
        openSettings()
        awaitText("Batalkan import terakhir")
        askUndo()
        compose.onNodeWithTag(UNDO_IMPORT_CONFIRM_TAG).performClick()

        awaitText("Import dibatalkan")
        awaitText("GitHub")
        compose.onNodeWithText("Bank").assertDoesNotExist()
        assertNull("the snapshot is used up", vault.snapshots.createdAt())

        openSettings()
        compose.onNodeWithText("Batalkan import terakhir").assertDoesNotExist()
    }

    @Test
    fun unreadableSnapshotChangesNothing() {
        vault.snapshots.write(ByteArray(80) { 1 })
        show()
        openSettings()
        awaitText("Batalkan import terakhir")
        askUndo()
        compose.onNodeWithTag(UNDO_IMPORT_CONFIRM_TAG).performClick()
        awaitText("Snapshot tidak bisa dibuka.")
        runBlocking { assertEquals(listOf("Bank"), titles()) }
    }

    private suspend fun titles() =
        repo.exportAll().map {
            it.versions
                .last()
                .fields.title
        }

    private companion object {
        const val DB_NAME = "stored-undo-import-nav-test.db"
    }
}
