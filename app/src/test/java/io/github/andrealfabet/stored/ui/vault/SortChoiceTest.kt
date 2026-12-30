package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Task 22.3: a first drag switches to Manual with one "Urungkan" for order and mode (REQ-18.6, REQ-18.7). */
@OptIn(ExperimentalCoroutinesApi::class)
class SortChoiceTest {
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val calls = mutableListOf<String>()
    private var stored = mapOf("a" to 0L, "b" to 1L, "c" to 2L)

    private fun choice(mode: SortMode): Pair<SortChoice, InMemoryListPrefs> {
        val prefs = InMemoryListPrefs(mode)
        val access =
            ManualOrderAccess(
                apply = { ids ->
                    calls += "apply $ids"
                    stored = ids.withIndex().associate { (i, id) -> id to i.toLong() }
                },
                snapshot = {
                    calls += "snapshot"
                    stored
                },
                restore = {
                    calls += "restore"
                    stored = it
                },
            )
        return SortChoice(scope, prefs, access) to prefs
    }

    @Test
    fun dropInManualWritesOnceAndOffersNothing() {
        val (choice, prefs) = choice(SortMode.MANUAL)
        choice.dropped(listOf("c", "a", "b"))
        assertEquals(listOf("apply [c, a, b]"), calls)
        assertEquals(SortMode.MANUAL, prefs.sortMode.value)
        assertNull(choice.undo.value)
    }

    @Test
    fun firstDropInAnotherModeSnapshotsThenSwitchesToManual() {
        val (choice, prefs) = choice(SortMode.AZ)
        choice.dropped(listOf("c", "a", "b"))
        assertEquals(listOf("snapshot", "apply [c, a, b]"), calls)
        assertEquals(SortMode.MANUAL, prefs.sortMode.value)
        val undo = checkNotNull(choice.undo.value)
        assertEquals(SortMode.AZ, undo.mode)
        assertEquals(mapOf("a" to 0L, "b" to 1L, "c" to 2L), undo.sortIndexes)
    }

    @Test
    fun urungkanPutsBackOrderAndMode() {
        val (choice, prefs) = choice(SortMode.ZA)
        choice.dropped(listOf("c", "a", "b"))
        choice.undo()
        assertEquals(mapOf("a" to 0L, "b" to 1L, "c" to 2L), stored)
        assertEquals(SortMode.ZA, prefs.sortMode.value)
        assertNull(choice.undo.value)
    }

    @Test
    fun urungkanIsOfferedForFiveSeconds() {
        val (choice, _) = choice(SortMode.RECENT)
        choice.dropped(listOf("b", "a", "c"))
        scope.advanceTimeBy(UNDO_MILLIS - 1)
        assertNotNull(choice.undo.value)
        scope.advanceTimeBy(2)
        assertNull(choice.undo.value)
    }

    @Test
    fun dismissedByADeleteTheChangeStays() {
        val (choice, prefs) = choice(SortMode.AZ)
        choice.dropped(listOf("c", "a", "b"))
        choice.dismissUndo()
        assertNull(choice.undo.value)
        assertEquals(SortMode.MANUAL, prefs.sortMode.value)
        assertEquals(listOf("snapshot", "apply [c, a, b]"), calls)
    }
}
