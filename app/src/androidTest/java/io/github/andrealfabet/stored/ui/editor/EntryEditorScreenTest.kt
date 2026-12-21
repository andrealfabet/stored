package io.github.andrealfabet.stored.ui.editor

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.domain.SaveEntryVersion
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 20.2: "Tambah entri" form (REQ-13.1, REQ-13.3, REQ-13.7). */
@RunWith(AndroidJUnit4::class)
class EntryEditorScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val store = FakeEntryVersions()
    private var saveCalls = 0
    private var closes = 0

    private fun setForm() {
        val save = SaveEntryVersion(store)
        val vm =
            EntryEditorViewModel(null) { id, draft ->
                saveCalls++
                save(id, draft)
            }
        compose.setContent { StoredTheme { EntryEditorScreen(vm, onClose = { closes++ }) } }
    }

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
        compose.waitUntil(5_000) { closes == 1 }

        assertEquals(1, saveCalls)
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
        assertEquals(0, closes)
        assertFalse(store.versions.isNotEmpty())
        save().assertIsEnabled()
    }
}
