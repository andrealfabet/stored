package io.github.andrealfabet.stored.ui.vault

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 21.5: swipe to edit and delete, Urungkan, TalkBack actions (REQ-16.1 to REQ-16.6, REQ-16.9). */
@RunWith(AndroidJUnit4::class)
class EntryListSwipeTest {
    @get:Rule
    val compose = storedComposeRule()

    private val all =
        listOf(
            projection("1", "GitHub", "dev.budi"),
            projection("2", "Bank Utama", null),
            projection("3", "Netflix", "keluarga"),
        )
    private val rows = MutableStateFlow(all)
    private val calls = mutableListOf<String>()
    private val edits = mutableListOf<String>()

    private fun projection(
        id: String,
        title: String,
        username: String?,
    ) = EntryRowProjection(id, sortIndex = 0, title = title, url = null, username = username, changedAt = 0)

    /** A fake repository: a soft delete hides rows, restore brings them back, purge only records. */
    private val access =
        EntryAccess(
            softDelete = { ids ->
                record("soft $ids")
                rows.value = rows.value.filterNot { it.id in ids }
            },
            restore = { ids ->
                record("restore $ids")
                rows.value = all.filter { it.id in ids || it in rows.value }
            },
            purge = { ids -> record("purge $ids") },
        )

    private fun record(call: String) = synchronized(calls) { calls += call }

    private fun calls(): List<String> = synchronized(calls) { calls.toList() }

    private fun show() {
        val vm = EntryListViewModel(rows, InMemoryListPrefs(SortMode.AZ), access, compute = Dispatchers.Main)
        compose.setContent {
            StoredTheme { EntryListRoute(vm, onAddEntry = {}, onSettings = {}, onEdit = { edits += it }) }
        }
        awaitList()
    }

    /** Waits for the first list. Later changes are covered by idling: the ViewModel sorts on the main thread here. */
    private fun awaitList() =
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag(ENTRY_LIST_TAG).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Vault masih kosong").fetchSemanticsNodes().isNotEmpty()
        }

    private fun row(id: String) = compose.onNodeWithTag(entryRowTag(id))

    /** Runs the TalkBack action [label] of row [id]. */
    private fun action(
        id: String,
        label: String,
    ) {
        val click = "Salin password ${titleOf(id)}"
        val node =
            compose
                .onNode(SemanticsMatcher(click) { it.config.getOrNull(SemanticsActions.OnClick)?.label == click })
                .fetchSemanticsNode()
        val custom = node.config[SemanticsActions.CustomActions].single { it.label == label }
        compose.runOnUiThread { custom.action() }
    }

    private fun titleOf(id: String) = all.single { it.id == id }.title

    @Test
    fun swipeLeftOpensTheFormAndTheRowComesBack() {
        show()
        row("1").performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(listOf("1"), edits) }
        compose.waitForIdle()
        row("1").assertExists()
        compose.onNodeWithText("GitHub").assertExists()
        assertEquals(emptyList<String>(), calls())
    }

    @Test
    fun swipeRightDeletesWithUrungkan() {
        show()
        row("1").performTouchInput { swipeRight() }
        compose.onNodeWithText("GitHub dihapus").assertExists()
        row("1").assertDoesNotExist()
        compose.onNodeWithText("Tambah").assertDoesNotExist()

        compose.onNodeWithText("Urungkan").performClick()
        row("1").assertExists()
        compose.onNodeWithText("GitHub dihapus").assertDoesNotExist()
        compose.onNodeWithText("Tambah").assertExists()
        assertEquals(listOf("soft [1]", "restore [1]"), calls())
    }

    @Test
    fun windowEndsAfterFiveSecondsAndPurges() {
        show()
        row("1").performTouchInput { swipeRight() }
        compose.onNodeWithText("GitHub dihapus").assertExists()
        compose.waitUntil(UNDO_MILLIS + 3_000) { "purge [1]" in calls() }
        compose.onNodeWithText("GitHub dihapus").assertDoesNotExist()
    }

    @Test
    fun releasedBeforeTheThresholdDoesNothing() {
        show()
        row("1").performTouchInput { swipeRight(startX = centerX, endX = centerX + 24f) }
        row("1").performTouchInput { swipeLeft(startX = centerX, endX = centerX - 24f) }
        compose.waitForIdle()
        row("1").assertExists()
        compose.onNodeWithText("GitHub dihapus").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls())
        assertEquals(emptyList<String>(), edits)
    }

    @Test
    fun secondDeletePurgesTheFirst() {
        show()
        row("1").performTouchInput { swipeRight() }
        compose.onNodeWithText("GitHub dihapus").assertExists()
        row("3").performTouchInput { swipeRight() }
        compose.onNodeWithText("Netflix dihapus").assertExists()
        compose.onNodeWithText("GitHub dihapus").assertDoesNotExist()
        assertEquals(listOf("soft [1]", "soft [3]", "purge [1]"), calls())
    }

    @Test
    fun deletingTheLastEntryStillOffersUrungkan() {
        rows.value = all.take(1)
        show()
        row("1").performTouchInput { swipeRight() }
        compose.onNodeWithText("Vault masih kosong").assertExists()
        compose.onNodeWithText("GitHub dihapus").assertExists()
        compose.onNodeWithText("Urungkan").performClick()
        row("1").assertExists()
    }

    @Test
    fun talkBackEditAndDeleteActions() {
        show()
        action("2", "Edit")
        compose.runOnIdle { assertEquals(listOf("2"), edits) }

        action("2", "Hapus")
        compose.onNodeWithText("Bank Utama dihapus").assertExists()
        assertEquals(listOf("soft [2]"), calls())
    }
}
