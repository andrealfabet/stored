package io.github.andrealfabet.stored.ui.history

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.domain.ReadHistory
import io.github.andrealfabet.stored.domain.restoredNote
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 25.1: the read-only "Riwayat versi" screen (REQ-22.3, REQ-22.5, REQ-23, REQ-25.1, REQ-25.3, REQ-25.4). */
@RunWith(AndroidJUnit4::class)
class HistoryScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    private val store = FakeEntryVersions()
    private var backs = 0
    private var gone = 0

    /**
     * v1 created; v2 URL emptied and password changed; v3 username changed; v4 restored from v2, so only the
     * username changes back (v2 and v3 share a password).
     */
    private fun seed(): String =
        runBlocking {
            val id = store.create(EntryFields("GitHub", "github.com", "budi-dev"), PASSWORDS[0].toCharArray())
            store.newVersion(id, EntryFields("GitHub", null, "budi-dev"), PASSWORDS[1].toCharArray())
            store.newVersion(id, EntryFields("GitHub", null, "dev.budi"), PASSWORDS[1].toCharArray())
            store.newVersion(id, EntryFields("GitHub", null, "budi-dev"), PASSWORDS[1].toCharArray(), restoredNote(2))
            id
        }

    private fun show(entryId: String) {
        val vm = HistoryViewModel(ReadHistory(store)(entryId))
        compose.setContent { StoredTheme { HistoryScreen(vm, onBack = { backs++ }, onGone = { gone++ }) } }
        awaitCards()
    }

    private fun awaitCards() =
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag(HISTORY_CARD_TAG).fetchSemanticsNodes().isNotEmpty()
        }

    private fun cardLabels(): List<String> =
        compose
            .onAllNodesWithTag(HISTORY_CARD_TAG)
            .fetchSemanticsNodes()
            .map {
                it.config
                    .getOrNull(SemanticsProperties.ContentDescription)
                    .orEmpty()
                    .joinToString()
            }

    @Test
    fun topBarCardsAndNote() {
        show(seed())
        compose.onNodeWithText("Riwayat versi").assertExists()
        compose.onNodeWithText("GitHub").assertExists()
        compose.onNodeWithContentDescription("Kembali").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)

        val labels = cardLabels()
        assertEquals(listOf("Versi 4", "Versi 3", "Versi 2", "Versi 1"), labels.map { it.substringBefore(",") })
        assertTrue(labels[0], labels[0].contains("Saat ini, Username diubah, Dipulihkan dari versi 2"))
        assertTrue(labels[0], labels[0].endsWith("Username: dev.budi menjadi budi-dev"))
        assertTrue(labels[1], labels[1].endsWith("Username diubah, Username: budi-dev menjadi dev.budi"))
        assertTrue(labels[2], labels[2].contains("URL diubah, Password diubah, URL: github.com menjadi (kosong)"))
        assertTrue(labels[3], labels[3].endsWith("Dibuat"))
        assertEquals("REQ-23.1: only the newest is current", 1, labels.count { "Saat ini" in it })
        assertTrue("password unchanged in v3 and v4", labels.take(2).none { "Password diubah" in it })

        compose.onNode(hasScrollAction()).performScrollToKey("note")
        compose.onNodeWithText(NOTE).assertExists()
    }

    @Test
    fun unreadablePasswordIsMarked() {
        val id = seed()
        store.tamperedVersions += id to 2
        show(id)
        val labels = cardLabels()
        assertTrue(labels[2], labels[2].contains("Password tidak bisa dibaca"))
        assertEquals(1, labels.count { "Password tidak bisa dibaca" in it })
    }

    @Test
    fun noPasswordAnywhereInTheSemanticsTree() {
        show(seed())
        compose.onNode(hasScrollAction()).performScrollToKey("note")
        for (merged in listOf(true, false)) {
            val root = compose.onNode(isRoot(), useUnmergedTree = !merged).fetchSemanticsNode()
            val words = allText(root)
            assertTrue(words.isNotEmpty())
            for (secret in PASSWORDS) assertTrue("REQ-23.5", words.none { secret in it })
        }
    }

    @Test
    fun backCallsOnBack() {
        show(seed())
        compose.onNodeWithContentDescription("Kembali").performClick()
        compose.runOnIdle { assertEquals(1, backs) }
    }

    @Test
    fun deletedEntryLeavesTheScreen() {
        val id = seed()
        show(id)
        compose.runOnIdle { assertEquals(0, gone) }
        store.delete(id)
        compose.waitUntil(5_000) { gone == 1 }
    }

    @Test
    fun lockDropsTheScreen() {
        val id = seed()
        var state by mutableStateOf<SessionState>(SessionState.Unlocked)
        compose.setContent {
            StoredTheme {
                StoredRoot(
                    state = state,
                    onboarding = {},
                    locked = { Text("Stored terkunci") },
                    unlocked = {
                        val vm = viewModel { HistoryViewModel(ReadHistory(store)(id)) }
                        HistoryScreen(vm, onBack = {}, onGone = {})
                    },
                )
            }
        }
        awaitCards()
        state = SessionState.Locked
        compose.onNodeWithText("Stored terkunci").assertExists()
        compose.onNodeWithText("Riwayat versi").assertDoesNotExist()
        assertTrue(compose.onAllNodesWithTag(HISTORY_CARD_TAG).fetchSemanticsNodes().isEmpty())
    }

    /** Every text, content description and editable text under [node]. */
    private fun allText(node: SemanticsNode): List<String> {
        val c = node.config
        val own =
            c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                listOfNotNull(c.getOrNull(SemanticsProperties.EditableText)?.text)
        return own + node.children.flatMap { allText(it) }
    }

    private companion object {
        val PASSWORDS = listOf("k7#Qm2vX!pL9", "Zr4!wq8Tn#2c")
        const val NOTE =
            "Memulihkan versi lama membuat versi baru. Riwayat tidak pernah ditimpa, dan password lama tidak pernah " +
                "ditampilkan di sini."
    }
}
