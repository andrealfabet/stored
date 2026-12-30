package io.github.andrealfabet.stored.ui.vault

import android.view.ViewConfiguration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.CopyResult
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tasks 21.1 to 21.4: list screen, search, tap to copy, double tap to reveal (REQ-11, REQ-12, REQ-14, REQ-15.1). */
@RunWith(AndroidJUnit4::class)
class EntryListScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    private val rows = MutableStateFlow(emptyList<EntryRowProjection>())
    private var adds = 0

    private val copies = mutableListOf<String>()
    private var copyResult: CopyResult = CopyResult.Copied

    private fun show(mode: SortMode = SortMode.AZ) {
        val vm = newVm(mode)
        compose.setContent { StoredTheme { ListRoute(vm) } }
        awaitList()
    }

    /** Waits for the first list. Later changes are covered by idling: the ViewModel sorts on the main thread here. */
    private fun awaitList() =
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag(ENTRY_LIST_TAG).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Vault masih kosong").fetchSemanticsNodes().isNotEmpty()
        }

    private fun newVm(mode: SortMode = SortMode.AZ) =
        EntryListViewModel(
            rows,
            InMemoryListPrefs(mode),
            EntryAccess(
                copy = { id ->
                    synchronized(copies) { copies += id }
                    copyResult
                },
                read = { PasswordRead.Ok("k7#Qm2vX!pL9".toCharArray()) },
            ),
            compute = Dispatchers.Main,
        )

    private fun copied(): List<String> = synchronized(copies) { copies.toList() }

    @Composable
    private fun ListRoute(vm: EntryListViewModel) = EntryListRoute(vm, onAddEntry = { adds++ }, onSettings = {})

    private fun search(text: String) {
        compose.onNodeWithContentDescription("Cari").performTextReplacement(text)
    }

    /** Ids of the rows on screen, top to bottom. */
    private fun shownIds(vararg ids: String) {
        val list = compose.onNodeWithTag(ENTRY_LIST_TAG).onChildren()
        list.assertCountEquals(ids.size)
        ids.forEachIndexed { i, id -> list[i].assert(hasTestTag(entryRowTag(id))) }
    }

    private val searchRows =
        listOf(
            projection("1", "GitHub", url = "https://github.com", username = "dev.budi"),
            projection("2", "Bank Utama", url = "https://bankutama.co.id"),
            projection("3", "Email kantor", username = "BUDI@kantor.co.id"),
            projection("4", "Netflix", username = "keluarga@surel.id"),
        )

    private fun projection(
        id: String,
        title: String,
        url: String? = null,
        username: String? = null,
    ) = EntryRowProjection(id, sortIndex = 0, title = title, url = url, username = username, changedAt = 0)

    @Test
    fun emptyVaultShowsUi05() {
        show()
        compose.onNodeWithText("Tambah entri").assertExists()
        compose.onNodeWithTag(ENTRY_LIST_TAG).assertDoesNotExist()
    }

    @Test
    fun entriesShowUi06WithEverySubtitleVariant() {
        rows.value =
            listOf(
                projection("1", "GitHub", url = "https://github.com", username = "dev.budi"),
                projection("2", "Bank Utama", url = "bankutama.co.id"),
                projection("3", "Router rumah", username = "admin"),
                projection("4", "Wi-Fi kantor"),
            )
        show()
        compose.onNodeWithTag(ENTRY_LIST_TAG).assertExists()
        compose.onNodeWithText("dev.budi · github.com").assertExists()
        compose.onNodeWithText("bankutama.co.id").assertExists()
        compose.onNodeWithText("admin").assertExists()
        compose.onNodeWithText("Tanpa username").assertExists()
        compose.onNodeWithText("G").assertExists()

        compose.onNodeWithText("Tambah").performClick()
        compose.runOnIdle { assertEquals(1, adds) }
    }

    @Test
    fun listFollowsAnAddWithoutReload() {
        rows.value = listOf(projection("1", "GitHub"))
        show()
        compose.onNodeWithText("GitHub").assertExists()

        rows.value = rows.value + projection("2", "Bank Utama")
        compose.onNodeWithText("Bank Utama").assertExists()
        compose.onNodeWithText("Tambah entri").assertDoesNotExist()
    }

    @Test
    fun rowsAreKeyedById() {
        rows.value = (1..60).map { projection("id-$it", "Entri %02d".format(it)) }
        show()
        compose.onNodeWithTag(ENTRY_LIST_TAG).performScrollToKey("id-60")
        compose.onNodeWithTag(entryRowTag("id-60")).assertExists()
    }

    @Test
    fun lastEntryDeletedShowsUi05Again() {
        rows.value = listOf(projection("1", "GitHub"))
        show()
        rows.value = emptyList()
        compose.onNodeWithText("Tambah entri").assertExists()
    }

    @Test
    fun searchFiltersByTitleUrlOrUsernameIgnoringCase() {
        rows.value = searchRows
        show()
        compose.onNodeWithText("Cari judul, URL, atau username").assertExists()

        search("GITHUB")
        shownIds("1")
        search("bankutama")
        shownIds("2")
        search("Budi")
        shownIds("3", "1")
    }

    @Test
    fun searchKeepsTheSortMode() {
        rows.value = searchRows
        show(SortMode.ZA)
        search("budi")
        shownIds("1", "3")
    }

    @Test
    fun noMatchShowsMessageInsteadOfList() {
        rows.value = searchRows
        show()
        search("zzz")
        compose.onNodeWithText("Tidak ada entri yang cocok").assertExists()
        compose.onNodeWithTag(ENTRY_LIST_TAG).assertDoesNotExist()
        compose.onNodeWithText("Tambah").assertExists()
    }

    @Test
    fun clearingTheSearchShowsEverythingAgain() {
        rows.value = searchRows
        show()
        search("zzz")
        compose.onNodeWithContentDescription("Kosongkan pencarian").performClick()
        shownIds("2", "3", "1", "4")
        compose.onNodeWithContentDescription("Kosongkan pencarian").assertDoesNotExist()

        search("git")
        search("")
        shownIds("2", "3", "1", "4")
    }

    @Test
    fun searchTextIsGoneAfterLock() {
        rows.value = searchRows
        var session by mutableStateOf<SessionState>(SessionState.Unlocked)
        lateinit var vm: EntryListViewModel
        compose.setContent {
            StoredTheme {
                StoredRoot(
                    state = session,
                    onboarding = {},
                    locked = { Text("Stored terkunci") },
                    unlocked = {
                        vm = viewModel { newVm() }
                        ListRoute(vm)
                    },
                )
            }
        }
        search("git")
        shownIds("1")
        val before = vm

        session = SessionState.Locked
        compose.onNodeWithText("Stored terkunci").assertExists()
        compose.runOnIdle { assertEquals("", before.query.text.toString()) }

        session = SessionState.Unlocked
        compose.onNodeWithText("Cari judul, URL, atau username").assertExists()
        shownIds("2", "3", "1", "4")
        compose.runOnIdle { assertNotSame(before, vm) }
    }

    @Test
    fun oneTapCopiesExactlyOnceBeforeTheDoubleTapTimeout() {
        rows.value = searchRows
        show()
        compose.mainClock.autoAdvance = false
        val start = compose.mainClock.currentTime

        compose.onNodeWithTag(entryRowTag("1")).performTouchInput { click() }
        compose.waitUntil(2_000) { copied().isNotEmpty() }
        // The copy did not wait for the double-tap window: the test clock has not moved past it.
        assertTrue(compose.mainClock.currentTime - start < ViewConfiguration.getDoubleTapTimeout())

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf("1"), copied())
    }

    @Test
    fun copiedMarkAndAnnouncementShowThenGo() {
        rows.value = searchRows
        show()
        compose.onNodeWithText("GitHub").performClick()
        compose.onNodeWithText("Disalin").assertExists()
        compose.onNodeWithContentDescription("Password GitHub disalin").assertExists()

        compose.waitUntil(COPIED_MARK_MILLIS + 2_000) {
            compose.onAllNodesWithText("Disalin").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription("Password GitHub disalin").assertDoesNotExist()
        assertEquals(listOf("1"), copied())
    }

    @Test
    fun readFailureShowsGenericMessageAndNoMark() {
        copyResult = CopyResult.ReadFailed
        rows.value = searchRows
        show()
        compose.onNodeWithText("GitHub").performClick()
        compose.onNodeWithText("Password tidak bisa dibaca").assertExists()
        compose.onNodeWithText("Disalin").assertDoesNotExist()
    }

    @Test
    fun talkBackClickActionCopies() {
        rows.value = searchRows
        show()
        compose.onNode(hasClickLabel("Salin password GitHub")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(2_000) { copied().isNotEmpty() }
        assertEquals(listOf("1"), copied())
    }

    @Test
    fun scrollAndLongPressDoNotCopy() {
        rows.value = (1..60).map { projection("id-$it", "Entri %02d".format(it)) }
        show()
        compose.onNodeWithTag(ENTRY_LIST_TAG).performTouchInput { swipeUp() }
        compose.onNodeWithTag(ENTRY_LIST_TAG).onChildren()[1].performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), copied())
    }

    @Test
    fun doubleTapOpensRevealAndCopiesOnlyOnce() {
        rows.value = searchRows
        show()
        compose.onNodeWithTag(entryRowTag("1")).performTouchInput { doubleClick() }
        compose.onNodeWithTag(REVEAL_TAG).assertExists()
        compose.onNodeWithText("dev.budi · 12 karakter").assertExists()
        compose.runOnIdle { assertEquals(listOf("1"), copied()) }

        compose.onNodeWithText("Tutup").performClick()
        compose.onNodeWithTag(REVEAL_TAG).assertDoesNotExist()
        assertEquals(listOf("1"), copied())
    }

    @Test
    fun talkBackActionOpensReveal() {
        rows.value = searchRows
        show()
        val row = compose.onNode(hasClickLabel("Salin password GitHub")).fetchSemanticsNode()
        val reveal = row.config[SemanticsActions.CustomActions].single { it.label == "Lihat password" }
        compose.runOnUiThread { reveal.action() }
        compose.onNodeWithTag(REVEAL_TAG).assertExists()
        assertEquals(emptyList<String>(), copied())
    }

    private fun hasClickLabel(label: String) =
        SemanticsMatcher("click label $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
}
