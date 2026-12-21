package io.github.andrealfabet.stored.ui.vault

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 21.1: the list screen (REQ-11.1 to REQ-11.6). */
@RunWith(AndroidJUnit4::class)
class EntryListScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val rows = MutableStateFlow(emptyList<EntryRowProjection>())
    private var adds = 0

    private fun show() {
        val vm = EntryListViewModel(rows, flowOf(SortMode.AZ))
        compose.setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            StoredTheme { EntryListScreen(state, onAddEntry = { adds++ }, onSettings = {}) }
        }
    }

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
}
