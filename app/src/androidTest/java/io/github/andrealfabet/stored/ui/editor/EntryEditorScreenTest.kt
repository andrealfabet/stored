package io.github.andrealfabet.stored.ui.editor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tasks 20.2 and 20.3: "Tambah entri" and "Edit entri" (REQ-13.1 to REQ-13.3, REQ-13.6 to REQ-13.11). */
@RunWith(AndroidJUnit4::class)
class EntryEditorScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    private val store = FakeEntryVersions()
    private val copies = mutableListOf<String>()
    private val exits = mutableListOf<EditorExit>()
    private val deleted = mutableListOf<String>()

    private fun setForm(entryId: String? = null) {
        val vm = newViewModel(entryId)
        compose.setContent { StoredTheme { EntryEditorScreen(vm, onExit = { exits += it }) } }
    }

    private fun newViewModel(entryId: String?) =
        EntryEditorViewModel(
            entryId,
            versions = { store },
            clipboard = { copies += String(it) },
            delete = { deleted += it },
        )

    /** An existing entry, version 1, in the store. */
    private fun seed(): String {
        val fields = EntryFields("GitHub", "github.com", "dev.budi")
        return runBlocking { store.create(fields, SECRET.toCharArray()) }
    }

    /** An existing entry, version 1, opened in the edit form. */
    private fun setEditForm(): String {
        val id = seed()
        setForm(id)
        compose.waitUntil(5_000) { fieldText("Judul") == "GitHub" }
        return id
    }

    private fun fieldText(label: String): String =
        compose
            .onNodeWithContentDescription(label)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.EditableText)
            ?.text
            .orEmpty()

    private fun type(
        label: String,
        text: String,
    ) = compose.onNodeWithContentDescription(label).performTextInput(text)

    private fun save() = compose.onNodeWithTag(EDITOR_SAVE_TAG)

    @Test
    fun addFormHasEmptyFieldsAndNoHistoryOrDelete() {
        setForm()
        compose.onNodeWithText("Tambah entri").assertExists()
        for (label in listOf("Judul", "URL", "Username", "Password")) {
            compose.onNodeWithContentDescription(label).assertExists()
        }
        compose.onNodeWithText("Hapus entri").assertDoesNotExist()
        compose.onNodeWithText("Riwayat versi").assertDoesNotExist()
        compose.onNodeWithText("Password lama tetap tersimpan di riwayat.").assertDoesNotExist()
        save().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun saveIsDisabledWhenEverythingIsEmpty() {
        setForm()
        save().assertIsNotEnabled()
    }

    @Test
    fun saveIsDisabledWhenTitleIsOnlySpaces() {
        setForm()
        type("Judul", "   ")
        type("Password", "k7#Qm2vX")
        save().assertIsNotEnabled()
    }

    @Test
    fun saveIsDisabledWhenPasswordIsEmpty() {
        setForm()
        type("Judul", "GitHub")
        type("Username", "dev.budi")
        save().assertIsNotEnabled()
    }

    @Test
    fun saveIsEnabledWithTitleAndPassword() {
        setForm()
        type("Judul", "GitHub")
        type("Password", " ")
        save().assertIsEnabled()
    }

    @Test
    fun saveWritesOnceThenCloses() {
        setForm()
        type("Judul", "  GitHub ")
        type("URL", "github.com")
        type("Password", "k7#Qm2vX!pL9")
        save().performClick()
        compose.waitUntil(5_000) { exits == listOf(EditorExit.Closed) }

        assertEquals(1, store.writes)
        val version =
            store.versions.values
                .single()
                .single()
        assertEquals(EntryFields("GitHub", "github.com", null), version.fields)
        assertEquals("k7#Qm2vX!pL9", String(version.password))
        // Once saved, the form cannot save again while it is leaving.
        save().assertIsNotEnabled()
    }

    @Test
    fun failedSaveKeepsTheFormOpen() {
        store.locked = true
        setForm()
        type("Judul", "GitHub")
        type("Password", "x")
        save().performClick()
        compose.onNodeWithText("Entri belum tersimpan. Coba simpan lagi.").assertExists()
        assertTrue(exits.isEmpty())
        assertFalse(store.versions.isNotEmpty())
        save().assertIsEnabled()
    }

    @Test
    fun editFormShowsTheCurrentVersion() {
        setEditForm()
        compose.onNodeWithText("Edit entri").assertExists()
        assertEquals("github.com", fieldText("URL"))
        assertEquals("dev.budi", fieldText("Username"))
        // Hidden, accessibility only gets bullets (STR-26); with the eye on it gets the loaded password.
        assertEquals("\u2022".repeat(SECRET.length), fieldText("Password"))
        compose.onNodeWithContentDescription("Tampilkan password").performClick()
        assertEquals(SECRET, fieldText("Password"))
        compose.onNodeWithText("Password lama tetap tersimpan di riwayat.").assertExists()
        compose.onNodeWithText("Versi 1 · diubah ", substring = true).assertExists()
    }

    @Test
    fun saveWithoutChangesWritesNothing() {
        setEditForm()
        save().performClick()
        compose.waitUntil(5_000) { exits == listOf(EditorExit.Closed) }
        assertEquals(1, store.writes)
    }

    @Test
    fun saveWithChangesWritesTheNextVersion() {
        val id = setEditForm()
        compose.onNodeWithContentDescription("Username").performTextReplacement("dev.ani")
        save().performClick()
        compose.waitUntil(5_000) { exits == listOf(EditorExit.Closed) }

        assertEquals(2, store.writes)
        val latest = store.versions.getValue(id).last()
        assertEquals(2, latest.versionNo)
        assertEquals(EntryFields("GitHub", "github.com", "dev.ani"), latest.fields)
        assertEquals(SECRET, String(latest.password))
    }

    @Test
    fun copyButtonsGoThroughTheClipboardGuard() {
        setEditForm()
        compose.onNodeWithContentDescription("Salin username").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithContentDescription("Salin URL").performClick()
        compose.runOnIdle { assertEquals(listOf("dev.budi", "github.com"), copies) }
    }

    @Test
    fun copyButtonIsOffWhileItsFieldIsEmpty() {
        setEditForm()
        compose.onNodeWithContentDescription("Username").performTextClearance()
        compose.onNodeWithContentDescription("Salin username").assertIsNotEnabled()
    }

    @Test
    fun unreadablePasswordKeepsSaveOff() {
        val id = runBlocking { store.create(EntryFields("GitHub", null, null), SECRET.toCharArray()) }
        store.tampered += id
        setForm(id)
        compose.onNodeWithText("Entri tidak bisa dibuka. Password tidak bisa dibaca.").assertExists()
        save().assertIsNotEnabled()
    }

    private companion object {
        const val SECRET = "k7#Qm2vX!pL9"
    }
}
