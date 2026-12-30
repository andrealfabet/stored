package io.github.andrealfabet.stored.ui.history

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.domain.ReadHistory
import io.github.andrealfabet.stored.domain.RestoreVersion
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 25.2: "Pulihkan" from the history screen (REQ-24.1, REQ-24.4 to REQ-24.6, ADR-23). */
@RunWith(AndroidJUnit4::class)
class HistoryRestoreTest {
    @get:Rule
    val compose = storedComposeRule()

    private val store = FakeEntryVersions()

    /** v1 "budi-dev", v2 "dev.budi" with a new password. */
    private fun seed(): String =
        runBlocking {
            val id = store.create(FIELDS, "one".toCharArray())
            store.newVersion(id, FIELDS.copy(username = "dev.budi"), "two".toCharArray())
            id
        }

    private fun show(entryId: String) {
        val vm = HistoryViewModel(ReadHistory(store)(entryId), restore = { RestoreVersion(store)(entryId, it) })
        compose.setContent { StoredTheme { HistoryScreen(vm, onBack = {}, onGone = {}) } }
        compose.waitUntil(5_000) { cardLabels().isNotEmpty() }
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

    private fun restoreButton(versionNo: Int) = compose.onNodeWithContentDescription("Pulihkan versi $versionNo")

    private fun awaitText(text: String) =
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }

    @Test
    fun everyVersionButTheCurrentOneHasAButton() {
        show(seed())
        restoreButton(1).assertIsEnabled().assertHeightIsAtLeast(48.dp)
        restoreButton(2).assertDoesNotExist()
    }

    @Test
    fun unreadableVersionCannotBeRestored() {
        val id = seed()
        runBlocking { store.newVersion(id, FIELDS, "three".toCharArray()) }
        store.tamperedVersions += id to 1
        show(id)
        restoreButton(1).assertIsNotEnabled()
        restoreButton(2).assertIsEnabled()
    }

    @Test
    fun restoreWritesOneVersionAndPutsItOnTop() {
        val id = seed()
        show(id)
        val writes = store.writes
        restoreButton(1).performClick()
        awaitText("Versi 1 dipulihkan")
        compose.waitUntil(5_000) { cardLabels().size == 3 }
        assertEquals(writes + 1, store.writes)
        val top = cardLabels().first()
        assertTrue(top, top.startsWith("Versi 3,") && "Saat ini" in top && "Dipulihkan dari versi 1" in top)
        // The new current version has no button; both older ones do.
        restoreButton(3).assertDoesNotExist()
        compose.onNode(hasScrollAction()).performScrollToKey(1)
        restoreButton(1).assertIsEnabled()
        restoreButton(2).assertExists()
        assertEquals(
            "budi-dev",
            store.versions
                .getValue(id)
                .last()
                .fields.username,
        )
    }

    @Test
    fun secondTapWhileRestoringWritesNothing() {
        val id = seed()
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val vm =
            HistoryViewModel(
                ReadHistory(store)(id),
                restore = {
                    calls++
                    gate.await()
                    RestoreVersion(store)(id, it)
                },
            )
        compose.setContent { StoredTheme { HistoryScreen(vm, onBack = {}, onGone = {}) } }
        compose.waitUntil(5_000) { cardLabels().isNotEmpty() }
        val writes = store.writes
        restoreButton(1).performClick()
        // ADR-23: every Pulihkan is off while one runs, so a second tap does nothing.
        restoreButton(1).assertIsNotEnabled()
        restoreButton(1).performClick()
        gate.complete(Unit)
        awaitText("Versi 1 dipulihkan")
        compose.waitUntil(5_000) { cardLabels().size == 3 }
        compose.runOnIdle {
            assertEquals(1, calls)
            assertEquals(writes + 1, store.writes)
        }
    }

    @Test
    fun sameContentWritesNothing() {
        val id = seed()
        runBlocking { store.newVersion(id, FIELDS, "one".toCharArray()) }
        show(id)
        val writes = store.writes
        restoreButton(1).performClick()
        awaitText("Versi 1 sama dengan versi saat ini")
        assertEquals(writes, store.writes)
        assertEquals(3, cardLabels().size)
    }

    @Test
    fun failureWritesNothingAndShowsAGeneralMessage() {
        val id = seed()
        show(id)
        val writes = store.writes
        // Locked between opening the screen and tapping: nothing can be read or written.
        store.locked = true
        restoreButton(1).performClick()
        awaitText("Versi belum dipulihkan. Coba lagi.")
        assertEquals(writes, store.writes)
        assertEquals(2, store.versions.getValue(id).size)
        restoreButton(1).assertIsEnabled()
    }

    private companion object {
        val FIELDS = EntryFields("GitHub", "github.com", "budi-dev")
    }
}
