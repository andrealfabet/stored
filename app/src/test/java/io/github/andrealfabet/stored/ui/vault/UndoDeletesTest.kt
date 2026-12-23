package io.github.andrealfabet.stored.ui.vault

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Task 21.5: soft delete with a 5 second Urungkan window (REQ-16.2, REQ-16.4 to REQ-16.6, ADR-15). */
@OptIn(ExperimentalCoroutinesApi::class)
class UndoDeletesTest {
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val calls = mutableListOf<String>()
    private var failSoftDelete = false

    private val undo =
        UndoDeletes(
            scope,
            EntryAccess(
                softDelete = {
                    if (failSoftDelete) error("closed")
                    calls += "soft $it"
                },
                restore = { calls += "restore $it" },
                purge = { calls += "purge $it" },
            ),
            titleOf = { mapOf("a" to "GitHub", "b" to "Bank").get(it) },
        )

    @Test
    fun dropAfterAnImportEndsTheOfferWithoutTouchingTheDatabase() {
        undo.delete(listOf("a"))
        undo.drop()
        assertNull(undo.state.value)
        undo.undo()
        scope.advanceTimeBy(UNDO_MILLIS + 1)
        // Task 30.2, REQ-29.8: neither restored nor purged; the imported vault may hold an entry with the same id.
        assertEquals(listOf("soft [a]"), calls)
    }

    @Test
    fun deleteMarksAtOnceAndPurgesAfterFiveSeconds() {
        undo.delete(listOf("a"))
        assertEquals(listOf("soft [a]"), calls)
        assertEquals(UndoDelete(listOf("a"), "GitHub"), undo.state.value)

        scope.advanceTimeBy(UNDO_MILLIS - 1)
        assertEquals(listOf("soft [a]"), calls)
        scope.advanceTimeBy(2)
        assertEquals(listOf("soft [a]", "purge [a]"), calls)
        assertNull(undo.state.value)
    }

    @Test
    fun undoRestoresAndNothingIsPurged() {
        undo.delete(listOf("a"))
        scope.advanceTimeBy(3_000)
        undo.undo()
        assertNull(undo.state.value)
        scope.advanceTimeBy(UNDO_MILLIS * 2)
        assertEquals(listOf("soft [a]", "restore [a]"), calls)
    }

    @Test
    fun nextDeletePurgesThePreviousAndStartsAFreshWindow() {
        undo.delete(listOf("a"))
        scope.advanceTimeBy(4_000)
        undo.delete(listOf("b"))
        assertEquals(listOf("soft [a]", "soft [b]", "purge [a]"), calls)
        assertEquals("Bank", undo.state.value?.title)

        scope.advanceTimeBy(4_000)
        assertEquals("Bank", undo.state.value?.title)
        scope.advanceTimeBy(1_001)
        assertEquals(listOf("soft [a]", "soft [b]", "purge [a]", "purge [b]"), calls)
    }

    @Test
    fun deleteFromTheFormOffersUndoWithoutDeletingAgain() {
        undo.deletedElsewhere("a")
        assertEquals("GitHub", undo.state.value?.title)
        undo.undo()
        scope.runCurrent()
        assertEquals(listOf("restore [a]"), calls)
    }

    @Test
    fun failedSoftDeleteOffersNothing() {
        failSoftDelete = true
        undo.delete(listOf("a"))
        assertNull(undo.state.value)
        scope.advanceTimeBy(UNDO_MILLIS * 2)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun unknownTitleIsNull() {
        undo.delete(listOf("zzz"))
        assertEquals(UndoDelete(listOf("zzz"), null), undo.state.value)
    }

    @Test
    fun repeatedDeleteOfThePendingEntryChangesNothing() {
        undo.delete(listOf("a"))
        undo.delete(listOf("a"))
        undo.deletedElsewhere("a")
        assertEquals(listOf("soft [a]"), calls)
        assertEquals("GitHub", undo.state.value?.title)
    }
}
