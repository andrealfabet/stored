package io.github.andrealfabet.stored.ui.vault

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tasks 21.1 and 21.2: the list screen and its search (REQ-11, REQ-12). */
@RunWith(AndroidJUnit4::class)
class EntryListScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val rows = MutableStateFlow(emptyList<EntryRowProjection>())
    private var adds = 0

    private fun show(mode: SortMode = SortMode.AZ) {
        val vm = EntryListViewModel(rows, flowOf(mode))
        compose.setContent { StoredTheme { ListRoute(vm) } }
    }

    @Composable
    private fun ListRoute(vm: EntryListViewModel) {
        val state by vm.state.collectAsStateWithLifecycle()
        EntryListScreen(state, vm.query, onAddEntry = { adds++ }, onSettings = {})
    }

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
                        vm = viewModel { EntryListViewModel(rows, flowOf(SortMode.AZ)) }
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
}
