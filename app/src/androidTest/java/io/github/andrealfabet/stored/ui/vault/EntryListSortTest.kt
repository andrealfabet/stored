package io.github.andrealfabet.stored.ui.vault

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.secureDialogWindows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 22.1: the "Urutan" chip and the "Urutkan daftar" sheet (REQ-18.1 to REQ-18.4, REQ-21.2). */
@RunWith(AndroidJUnit4::class)
class EntryListSortTest {
    @get:Rule
    val compose = storedComposeRule()

    private val rows =
        MutableStateFlow(
            listOf(
                projection("1", "Bank Utama", sortIndex = 2, changedAt = 10),
                projection("2", "GitHub", sortIndex = 0, changedAt = 30),
                projection("3", "Netflix", sortIndex = 1, changedAt = 20),
            ),
        )
    private val prefs = InMemoryListPrefs(SortMode.AZ)

    private fun projection(
        id: String,
        title: String,
        sortIndex: Long,
        changedAt: Long,
    ) = EntryRowProjection(id, sortIndex, title, url = null, username = null, changedAt = changedAt)

    private fun show() {
        val vm = EntryListViewModel(rows, prefs, compute = Dispatchers.Main)
        compose.setContent { StoredTheme { EntryListRoute(vm, onAddEntry = {}, onSettings = {}) } }
        awaitList()
    }

    /** Waits for the first list. Later changes are covered by idling: the ViewModel sorts on the main thread here. */
    private fun awaitList() {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(ENTRY_LIST_TAG).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Ids of the rows on screen, top to bottom. */
    private fun shownIds(vararg ids: String) {
        val list = compose.onNodeWithTag(ENTRY_LIST_TAG).onChildren()
        list.assertCountEquals(ids.size)
        ids.forEachIndexed { i, id -> list[i].assert(hasTestTag(entryRowTag(id))) }
    }

    private fun option(label: String) =
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected).and(
                SemanticsMatcher("has text $label") { node ->
                    node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { it.text == label }
                },
            ),
            useUnmergedTree = false,
        )

    /** The chip; its text "Urutan: <mode>" is folded into the label "Ubah urutan, saat ini <mode>". */
    private fun chip(mode: String) = compose.onNodeWithContentDescription("Ubah urutan, saat ini $mode")

    private fun chooseOrder(label: String) {
        compose.onNodeWithContentDescription("Ubah urutan, saat ini", substring = true).performClick()
        option(label).performClick()
        compose.onNodeWithTag(SORT_SHEET_TAG).assertDoesNotExist()
    }

    @Test
    fun chipNamesTheModeAndOpensTheSheet() {
        show()
        chip("A–Z").performClick()

        compose.onNodeWithTag(SORT_SHEET_TAG).assertExists()
        compose.onNodeWithText("Urutkan daftar").assertExists()
        option("A–Z").assert(isSelected())
        listOf("Z–A", "Terakhir diubah", "Manual").forEach { option(it).assert(isNotSelected()) }
        compose.onNodeWithText("Atur sendiri: tekan lama, lalu seret").assertExists()
        compose.onNodeWithText("Pilihan ini diingat. Urutan manual ikut tersimpan di backup.").assertExists()
    }

    /** Accessibility reports the chip as lower than it is here; see A11yExceptions. */
    @Test
    fun chipTakesTapsOnItsLowerEdgeOverAScrolledList() {
        rows.value = (1..60).map { projection("id-$it", "Entri %02d".format(it), sortIndex = 0, changedAt = 0) }
        show()
        compose.onNodeWithTag(ENTRY_LIST_TAG).performScrollToKey("id-60")
        chip("A–Z").assertHeightIsAtLeast(48.dp).performTouchInput { click(bottomCenter - Offset(0f, 2f)) }
        compose.onNodeWithTag(SORT_SHEET_TAG).assertExists()
    }

    @Test
    fun sheetOpensInASecureWindow() {
        show()
        chip("A–Z").performClick()
        compose.onNodeWithTag(SORT_SHEET_TAG).assertExists()
        assertEquals(1, secureDialogWindows(filteringTouches = false))
    }

    @Test
    fun choiceAppliesAtOnceAndIsSaved() {
        show()
        shownIds("1", "2", "3")

        chooseOrder("Z–A")
        shownIds("3", "2", "1")
        chip("Z–A").assertExists()
        assertEquals(SortMode.ZA, prefs.sortMode.value)

        chooseOrder("Terakhir diubah")
        shownIds("2", "3", "1")
        chooseOrder("Manual")
        shownIds("2", "3", "1")
        assertEquals(SortMode.MANUAL, prefs.sortMode.value)
    }

    @Test
    fun chosenOrderIsUsedAgainAfterLockAndUnlock() {
        var session by mutableStateOf<SessionState>(SessionState.Unlocked)
        compose.setContent {
            StoredTheme {
                StoredRoot(
                    state = session,
                    onboarding = {},
                    locked = { Text("Stored terkunci") },
                    unlocked = {
                        val vm = viewModel { EntryListViewModel(rows, prefs, compute = Dispatchers.Main) }
                        EntryListRoute(vm, onAddEntry = {}, onSettings = {})
                    },
                )
            }
        }
        awaitList()
        chooseOrder("Terakhir diubah")

        session = SessionState.Locked
        compose.onNodeWithText("Stored terkunci").assertExists()
        session = SessionState.Unlocked
        awaitList()
        chip("Terakhir diubah").assertExists()
        shownIds("2", "3", "1")
    }

    @Test
    fun chipIsHiddenInSelectMode() {
        val vm = EntryListViewModel(rows, prefs, compute = Dispatchers.Main)
        compose.setContent { StoredTheme { EntryListRoute(vm, onAddEntry = {}, onSettings = {}) } }
        awaitList()
        chip("A–Z").assertExists()
        compose.runOnIdle { vm.selection.start("1") }
        compose.onNodeWithText("1 dipilih").assertExists()
        chip("A–Z").assertDoesNotExist()
    }
}
