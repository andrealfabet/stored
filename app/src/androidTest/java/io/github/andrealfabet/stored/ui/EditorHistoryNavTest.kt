package io.github.andrealfabet.stored.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.OpenDatabase
import io.github.andrealfabet.stored.data.StoredDatabase
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.vault.entryRowTag
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * Task 25.3 through the vault graph: form, "Riwayat versi" on top of it, and back (REQ-22.1, REQ-22.4, REQ-24.8,
 * ADR-22), over a real Room + SQLCipher database.
 */
@RunWith(AndroidJUnit4::class)
class EditorHistoryNavTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = storedComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var open: OpenDatabase
    private lateinit var repo: EntryRepository
    private lateinit var id: String

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        open = StoredDatabase.open(context, ByteArray(32) { 9 }, DB_NAME)
        repo = EntryRepository(open.db.entryDao(), fieldKeyCopy = { ByteArray(32) { 3 } })
        id =
            runBlocking {
                val created = repo.create(FIELDS, "one".toCharArray())
                repo.newVersion(created, FIELDS.copy(username = "dev.budi"), "two".toCharArray())
                created
            }
        val vault = TestVault(tmp.newFolder("vault"))
        val services =
            VaultServices(vault.session, FakeBiometricGate(), vault.prefs, vault.listPrefs, clipboard = {}) { repo }
        compose.setContent { StoredTheme { VaultNavHost(services) } }
        awaitText("GitHub")
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(DB_NAME)
    }

    private fun awaitText(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(5_000) {
        compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }

    private fun fieldText(label: String): String =
        compose
            .onNodeWithContentDescription(label)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.EditableText)
            ?.text
            .orEmpty()

    /** List, swipe to "Edit entri", then the version row. */
    private fun openHistory() {
        compose.onNodeWithTag(entryRowTag(id)).performTouchInput { swipeLeft() }
        awaitText("Versi 2 · diubah", substring = true)
        compose.onNodeWithContentDescription("Riwayat versi").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Pulihkan versi 1").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun back() = compose.onNodeWithContentDescription("Kembali").performClick()

    @Test
    fun backAfterRestoreShowsTheRestoredVersion() {
        openHistory()
        compose.onNodeWithContentDescription("Pulihkan versi 1").performClick()
        awaitText("Versi 1 dipulihkan")
        back()
        awaitText("Versi 3 · diubah", substring = true)
        compose.waitUntil(5_000) { fieldText("Username") == "budi-dev" }
        compose.onNodeWithText("Edit entri").assertExists()
    }

    @Test
    fun backWithoutRestoreDoesNotReload() {
        openHistory()
        // Written elsewhere while the history is open: the form has no reason to load again.
        runBlocking { repo.newVersion(id, FIELDS.copy(username = "other"), "three".toCharArray()) }
        back()
        awaitText("Versi 2 · diubah", substring = true)
        assertEquals("dev.budi", fieldText("Username"))
    }

    private companion object {
        const val DB_NAME = "stored-editor-history-nav-test.db"
        val FIELDS = EntryFields("GitHub", "github.com", "budi-dev")
    }
}
