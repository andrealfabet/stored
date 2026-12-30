package io.github.andrealfabet.stored.ui.editor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 25.3: the form's version row opens the history (REQ-22.1, REQ-22.2, REQ-22.4). */
@RunWith(AndroidJUnit4::class)
class EntryEditorHistoryTest {
    @get:Rule
    val compose = storedComposeRule()

    private val store = FakeEntryVersions()
    private val opened = mutableListOf<String>()
    private lateinit var vm: EntryEditorViewModel

    private fun open(): String {
        val id = runBlocking { store.create(FIELDS, "one".toCharArray()) }
        runBlocking { store.newVersion(id, FIELDS.copy(username = "dev.budi"), "two".toCharArray()) }
        vm = EntryEditorViewModel(id, versions = { store }, clipboard = {})
        compose.setContent {
            StoredTheme { EntryEditorScreen(vm, onExit = {}, onOpenHistory = { opened += it }) }
        }
        compose.waitUntil(5_000) { !vm.loading }
        return id
    }

    private fun versionRow() = compose.onNodeWithContentDescription("Riwayat versi")

    private fun fieldText(label: String): String =
        compose
            .onNodeWithContentDescription(label)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.EditableText)
            ?.text
            .orEmpty()

    @Test
    fun versionRowIsAButtonThatOpensTheHistory() {
        val id = open()
        versionRow().assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Versi 2 · diubah", substring = true).assertExists()
        versionRow().performClick()
        compose.onNodeWithText("Buang perubahan?").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(id), opened) }
    }

    @Test
    fun changesAskFirstAndBatalStaysInTheForm() {
        open()
        compose.onNodeWithContentDescription("Judul").performTextInput(" Pro")
        versionRow().performClick()
        compose.onNodeWithText("Buang perubahan?").assertExists()
        compose.onNodeWithText("Batal").performClick()
        compose.onNodeWithText("Buang perubahan?").assertDoesNotExist()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
        assertEquals("GitHub Pro", fieldText("Judul"))
    }

    @Test
    fun buangOpensTheHistoryAndDropsTheChanges() {
        val id = open()
        compose.onNodeWithContentDescription("Judul").performTextInput(" Pro")
        compose.onNodeWithContentDescription("Password").performTextInput("x")
        versionRow().performClick()
        compose.onNodeWithTag(EDITOR_CONFIRM_TAG).performClick()
        compose.runOnIdle { assertEquals(listOf(id), opened) }
        assertEquals("GitHub", fieldText("Judul"))
        compose.runOnIdle { assertTrue(!vm.hasChanges) }
    }

    @Test
    fun reloadShowsTheVersionThatIsCurrentNow() {
        val id = open()
        runBlocking { store.newVersion(id, FIELDS, "one".toCharArray(), "restored:1") }
        compose.runOnIdle { vm.reload() }
        compose.waitUntil(5_000) { !vm.loading && fieldText("Username") == "budi-dev" }
        compose.onNodeWithText("Versi 3 · diubah", substring = true).assertExists()
        compose.runOnIdle { assertTrue(!vm.hasChanges) }
    }

    private companion object {
        val FIELDS = EntryFields("GitHub", "github.com", "budi-dev")
    }
}
