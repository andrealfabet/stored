package io.github.andrealfabet.stored.ui.vault

import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.CopyResult
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.secureDialogWindows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 21.6: select mode and delete many (REQ-14.5, REQ-16.8, REQ-17.1 to REQ-17.6). */
@RunWith(AndroidJUnit4::class)
class EntryListSelectTest {
    @get:Rule
    val compose = storedAndroidComposeRule<ComponentActivity>()

    private val all =
        listOf(
            projection("1", "GitHub", "dev.budi"),
            projection("2", "Bank Utama", null),
            projection("3", "Email kantor", "budi@kantor.co.id"),
            projection("4", "Netflix", "keluarga"),
        )
    private val rows = MutableStateFlow(all)
    private val calls = mutableListOf<String>()

    private fun projection(
        id: String,
        title: String,
        username: String?,
    ) = EntryRowProjection(id, sortIndex = 0, title = title, url = null, username = username, changedAt = 0)

    private fun record(call: String) = synchronized(calls) { calls += call }

    private fun calls(): List<String> = synchronized(calls) { calls.toList() }

    private val access =
        EntryAccess(
            copy = { id ->
                record("copy $id")
                CopyResult.Copied
            },
            softDelete = { ids ->
                record("soft ${ids.sorted()}")
                rows.value = rows.value.filterNot { it.id in ids }
            },
            restore = { ids ->
                record("restore ${ids.sorted()}")
                rows.value = all.filter { it.id in ids || it in rows.value }
            },
        )

    private fun show() {
        val vm = EntryListViewModel(rows, InMemoryListPrefs(SortMode.AZ), access, compute = Dispatchers.Main)
        compose.setContent { StoredTheme { EntryListRoute(vm, onAddEntry = {}, onSettings = {}) } }
        awaitList()
    }

    /** Waits for the first list. Later changes are covered by idling: the ViewModel sorts on the main thread here. */
    private fun awaitList() =
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag(ENTRY_LIST_TAG).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Vault masih kosong").fetchSemanticsNodes().isNotEmpty()
        }

    private fun row(id: String) = compose.onNodeWithTag(entryRowTag(id))

    private fun select(title: String) = compose.onNodeWithContentDescription("Pilih $title")

    private fun checked(on: Boolean) =
        SemanticsMatcher.expectValue(
            SemanticsProperties.ToggleableState,
            if (on) ToggleableState.On else ToggleableState.Off,
        )

    /**
     * Holds row [id] past the long-press timeout, then lifts. Down and up go in separately so the timeout is seen
     * before the up, as on a device (`longClick()` sends both in one batch).
     */
    private fun longPress(id: String) {
        row(id).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 200L)
        row(id).performTouchInput { up() }
        compose.waitForIdle()
    }

    @Test
    fun longPressEntersSelectModeWithThatRow() {
        show()
        longPress("1")
        compose.onNodeWithText("1 dipilih").assertExists()
        compose.onNodeWithContentDescription("Batal pilih").assertExists()
        compose.onNodeWithText("Pilih semua").assertExists()
        compose.onNodeWithText("Hapus 1 entri").assertExists()
        select("GitHub").assert(isToggleable()).assert(checked(true))
        select("Netflix").assert(checked(false))
        // ui-08 has neither search nor Tambah.
        compose.onNodeWithContentDescription("Cari").assertDoesNotExist()
        compose.onNodeWithText("Tambah").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls())
    }

    @Test
    fun tapSelectsInsteadOfCopyingAndTheLastDeselectExits() {
        show()
        longPress("1")
        row("4").performClick()
        compose.onNodeWithText("2 dipilih").assertExists()
        select("Netflix").assert(checked(true))

        row("4").performClick()
        row("1").performClick()
        compose.onNodeWithText("1 dipilih").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cari").assertExists()
        assertEquals(emptyList<String>(), calls())
    }

    @Test
    fun batalPilihAndBackExit() {
        show()
        longPress("1")
        compose.onNodeWithContentDescription("Batal pilih").performClick()
        compose.onNodeWithContentDescription("Cari").assertExists()

        longPress("2")
        compose.onNodeWithText("1 dipilih").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("Cari").assertExists()
        compose.onNodeWithText("1 dipilih").assertDoesNotExist()
    }

    @Test
    fun selectAllWhileSearchingTakesOnlyTheResults() {
        show()
        compose.onNodeWithContentDescription("Cari").performTextReplacement("budi")
        longPress("3")
        compose.onNodeWithText("Pilih semua").performClick()
        compose.onNodeWithText("2 dipilih").assertExists()
        select("GitHub").assert(checked(true))
        select("Email kantor").assert(checked(true))
        row("2").assertDoesNotExist()
    }

    @Test
    fun swipeIsOffInSelectMode() {
        show()
        longPress("1")
        row("2").performTouchInput { swipeRight() }
        compose.waitForIdle()
        row("2").assertExists()
        compose.onNodeWithText("1 dipilih").assertExists()
        assertEquals(emptyList<String>(), calls())
    }

    @Test
    fun deleteManyConfirmsInASecureDialogThenOneUrungkanForAll() {
        show()
        longPress("1")
        row("4").performClick()
        compose.onNodeWithText("Hapus 2 entri").performClick()

        compose.onNodeWithText("Hapus 2 entri?").assertExists()
        assertEquals(1, secureDialogWindows(filteringTouches = true))
        compose.onNodeWithTag(SELECT_CONFIRM_TAG).performClick()

        compose.onNodeWithText("2 entri dihapus").assertExists()
        row("1").assertDoesNotExist()
        row("4").assertDoesNotExist()
        compose.onNodeWithText("2 dipilih").assertDoesNotExist()
        assertEquals(listOf("soft [1, 4]"), calls())

        compose.onNodeWithText("Urungkan").performClick()
        row("1").assertExists()
        row("4").assertExists()
        assertEquals(listOf("soft [1, 4]", "restore [1, 4]"), calls())
    }

    @Test
    fun cancellingTheDialogKeepsTheSelection() {
        show()
        longPress("1")
        compose.onNodeWithText("Hapus 1 entri").performClick()
        compose.onNodeWithText("Batal").performClick()
        compose.onNodeWithText("Hapus 1 entri?").assertDoesNotExist()
        compose.onNodeWithText("1 dipilih").assertExists()
        assertEquals(emptyList<String>(), calls())
    }
}
