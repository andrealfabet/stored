package io.github.andrealfabet.stored.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.OpenDatabase
import io.github.andrealfabet.stored.data.StoredDatabase
import io.github.andrealfabet.stored.data.backup.BackupContainer
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.data.backup.FakeDocumentAccess
import io.github.andrealfabet.stored.data.backup.PayloadCodec
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.backup.IMPORT_OPEN_TAG
import io.github.andrealfabet.stored.ui.backup.IMPORT_REPLACE_TAG
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * Task 30.2 through the vault graph, over a real Room + SQLCipher database: Settings, "Import backup", the file,
 * the password, the summary, then the list with the backup's entries and "Vault dipulihkan dari backup"
 * (REQ-28.1, REQ-29.4, REQ-29.6, REQ-29.8, ADR-31). The system picker is replaced by a fake document source.
 */
@RunWith(AndroidJUnit4::class)
class ImportNavTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = storedComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val docs = FakeDocumentAccess()
    private lateinit var open: OpenDatabase
    private lateinit var repo: EntryRepository
    private lateinit var vault: TestVault
    private var pickerAnswer: String? = URI

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        open = StoredDatabase.open(context, ByteArray(32) { 9 }, DB_NAME)
        repo = EntryRepository(open.db.entryDao(), fieldKeyCopy = { ByteArray(32) { 3 } })
        vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("48291375".toCharArray())
            repo.create(EntryFields("GitHub", "github.com", "budi-dev"), "one".toCharArray())
        }
        putBackup()
        val services =
            VaultServices(
                vault.session,
                FakeBiometricGate(),
                vault.prefs,
                vault.listPrefs,
                clipboard = {},
                backup =
                    BackupServices(
                        snapshots = vault.snapshots,
                        openDocument = DocumentSource(docs) { pickerAnswer },
                    ),
            ) { repo }
        compose.setContent { StoredTheme { VaultNavHost(services) } }
        awaitText("GitHub")
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(DB_NAME)
    }

    /** A `.stored` file with one entry "Bank" of two versions, under [PASSWORD], with cheap Argon2id costs. */
    private fun putBackup() {
        val container = BackupContainer()
        val payload =
            BackupPayload(
                1_764_599_400_000L,
                "0.4.0",
                SortMode.ZA,
                listOf(
                    BackupEntry(
                        "bank",
                        10,
                        0,
                        listOf(
                            BackupVersion("bank-1", 1, 10, BANK, "b4nk".toByteArray(), null),
                            BackupVersion("bank-2", 2, 11, BANK, "b4nk-2".toByteArray(), null),
                        ),
                    ),
                ),
            )
        val header = container.newHeader(Argon2Params(8 * 1024, 1, 1))
        val key = container.passwordKey(PASSWORD.toCharArray(), header)
        docs.documents[URI] = container.seal(PayloadCodec.encode(payload), header, key)
        docs.names[URI] = "stored-backup-2026-12-01.stored"
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openImport() {
        compose.onNodeWithContentDescription("Pengaturan").performClick()
        awaitText("Import backup")
        compose.onNodeWithText("Import backup").performScrollTo().performClick()
    }

    @Test
    fun importReplacesTheVaultAndTheListSaysSo() {
        openImport()
        awaitText("stored-backup-2026-12-01.stored")
        compose.onNodeWithContentDescription("Password backup").performTextInput(PASSWORD)
        compose.onNodeWithTag(IMPORT_OPEN_TAG).performSemanticsAction(SemanticsActions.OnClick)
        awaitText("File berhasil dibuka")
        compose.onNodeWithText("Vault saat ini (1 entri) akan diganti seluruhnya dengan isi backup ini.").assertExists()
        compose.onNodeWithTag(IMPORT_REPLACE_TAG).performClick()

        awaitText("Vault dipulihkan dari backup")
        awaitText("Bank")
        compose.onNodeWithText("GitHub").assertDoesNotExist()
        compose.onNodeWithText("Urungkan").assertDoesNotExist()
        runBlocking {
            assertEquals(SortMode.ZA, vault.listPrefs.sortMode.first())
            assertEquals(
                listOf(1, 2),
                repo
                    .exportAll()
                    .single()
                    .versions
                    .map { it.versionNo },
            )
        }
        assertNotNull("the vault before the import was kept", vault.snapshots.createdAt())
    }

    @Test
    fun closingThePickerStaysInSettings() {
        pickerAnswer = null
        openImport()
        awaitText("Backup vault")
        compose.onNodeWithText("Import backup").assertExists()
        compose.onNodeWithText("Password backup").assertDoesNotExist()
        runBlocking { assertEquals(1, repo.observeLiveCount().first()) }
    }

    private companion object {
        const val DB_NAME = "stored-import-nav-test.db"
        const val URI = "content://docs/stored-backup-2026-12-01.stored"
        const val PASSWORD = "backup-rahasia-2026"
        val BANK = EntryFields("Bank", null, "budi")
    }
}
