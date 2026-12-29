package io.github.andrealfabet.stored.ui.editor

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.secureDialogWindows
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 20.4: discard changes, delete from the form, and clearing the form when it closes (REQ-13.12, REQ-13.13). */
@RunWith(AndroidJUnit4::class)
class EntryEditorCloseTest {
    @get:Rule
    val compose = storedComposeRule()

    private val store = FakeEntryVersions()
    private val exits = mutableListOf<EditorExit>()
    private val deleted = mutableListOf<String>()

    private fun newViewModel(entryId: String?) =
        EntryEditorViewModel(entryId, versions = { store }, clipboard = {}, delete = { deleted += it })

    private fun seed(): String {
        val fields = EntryFields("GitHub", "github.com", "dev.budi")
        return runBlocking { store.create(fields, SECRET.toCharArray()) }
    }

    private fun show(vm: EntryEditorViewModel) {
        compose.setContent { StoredTheme { EntryEditorScreen(vm, onExit = { exits += it }) } }
        compose.waitUntil(5_000) { !vm.loading }
    }

    private fun back() = compose.onNodeWithContentDescription("Kembali").performClick()

    private fun confirm() = compose.onNodeWithTag(EDITOR_CONFIRM_TAG)

    private fun wiped() = store.handedOut.isNotEmpty() && store.handedOut.all { a -> a.all { it == '\u0000' } }

    private fun assertCleared(vm: EntryEditorViewModel) =
        compose.runOnIdle {
            for (field in listOf(vm.title, vm.url, vm.username, vm.password)) assertEquals("", field.text.toString())
        }

    @Test
    fun backWithoutChangesClosesAtOnce() {
        show(newViewModel(null))
        back()
        compose.onNodeWithText("Buang perubahan?").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(EditorExit.Closed), exits) }
    }

    @Test
    fun openedEntryIsNotAChange() {
        show(newViewModel(seed()))
        back()
        compose.onNodeWithText("Buang perubahan?").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(EditorExit.Closed), exits) }
    }

    @Test
    fun backWithChangesAsksInASecureDialog() {
        show(newViewModel(null))
        compose.onNodeWithContentDescription("Judul").performTextInput("GitHub")
        back()
        compose.onNodeWithText("Buang perubahan?").assertExists()
        assertEquals("REQ-7.2: the dialog window is FLAG_SECURE", 1, secureDialogWindows(filteringTouches = false))
        compose.runOnIdle { assertTrue(exits.isEmpty()) }

        compose.onNodeWithText("Batal").performClick()
        compose.onNodeWithText("Buang perubahan?").assertDoesNotExist()
        compose.runOnIdle { assertTrue(exits.isEmpty()) }

        back()
        confirm().performClick()
        compose.runOnIdle { assertEquals(listOf(EditorExit.Closed), exits) }
    }

    @Test
    fun changedPasswordAsksBeforeLeaving() {
        show(newViewModel(seed()))
        compose.onNodeWithContentDescription("Password").performTextInput("x")
        back()
        compose.onNodeWithText("Buang perubahan?").assertExists()
    }

    @Test
    fun deleteAsksInASecureFilteringDialogThenSoftDeletes() {
        val id = seed()
        show(newViewModel(id))
        compose.onNodeWithText("Hapus entri").performClick()
        compose.onNodeWithText("Hapus GitHub?").assertExists()
        assertEquals("REQ-7.2, REQ-7.3", 1, secureDialogWindows(filteringTouches = true))
        compose.runOnIdle { assertTrue(deleted.isEmpty()) }

        confirm().performClick()
        compose.waitUntil(5_000) { exits.isNotEmpty() }
        assertEquals(listOf(id), deleted)
        assertEquals(listOf<EditorExit>(EditorExit.Deleted(id)), exits)
    }

    @Test
    fun cancellingDeleteKeepsTheEntry() {
        show(newViewModel(seed()))
        compose.onNodeWithText("Hapus entri").performClick()
        compose.onNodeWithText("Batal").performClick()
        compose.onNodeWithText("Hapus GitHub?").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(deleted.isEmpty())
            assertTrue(exits.isEmpty())
        }
    }

    @Test
    fun fieldsAndPasswordCopyAreClearedWhenTheFormCloses() {
        val viewModels = ViewModelStore()
        val id = seed()
        val factory = viewModelFactory { initializer { newViewModel(id) } }
        val vm = ViewModelProvider.create(viewModels, factory)[EntryEditorViewModel::class]
        show(vm)
        compose.onNodeWithContentDescription("Password").performTextInput("-new")
        assertTrue(!wiped())

        // What the back stack does when the form's entry is popped.
        compose.runOnIdle { viewModels.clear() }
        assertCleared(vm)
        assertTrue(wiped())
    }

    @Test
    fun fieldsAndPasswordCopyAreClearedOnLock() {
        val id = seed()
        var state by mutableStateOf<SessionState>(SessionState.Unlocked)
        lateinit var vm: EntryEditorViewModel
        compose.setContent {
            StoredTheme {
                StoredRoot(
                    state = state,
                    onboarding = {},
                    locked = { Text("Stored terkunci") },
                    unlocked = {
                        vm = viewModel { newViewModel(id) }
                        EntryEditorScreen(vm, onExit = { exits += it })
                    },
                )
            }
        }
        compose.waitUntil(5_000) { !vm.loading }
        compose.onNodeWithContentDescription("Password").performTextInput("-new")

        state = SessionState.Locked
        compose.onNodeWithText("Stored terkunci").assertExists()
        assertCleared(vm)
        assertTrue(wiped())
    }

    private companion object {
        const val SECRET = "k7#Qm2vX!pL9"
    }
}
