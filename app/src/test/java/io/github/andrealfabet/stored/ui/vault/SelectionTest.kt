package io.github.andrealfabet.stored.ui.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 21.6: select mode state (REQ-17.1, REQ-17.3, REQ-17.6). */
class SelectionTest {
    private val selection = Selection()

    @Test
    fun longPressStartsTheModeWithThatRow() {
        assertFalse(selection.active)
        selection.start("a")
        assertTrue(selection.active)
        assertEquals(setOf("a"), selection.state.value)
    }

    @Test
    fun tapsToggleAndTheLastDeselectEndsTheMode() {
        selection.toggle("a")
        assertNull(selection.state.value)

        selection.start("a")
        selection.toggle("b")
        assertEquals(setOf("a", "b"), selection.state.value)
        selection.toggle("a")
        selection.toggle("b")
        assertNull(selection.state.value)
    }

    @Test
    fun selectAllTakesOnlyTheVisibleRows() {
        selection.selectAll(listOf("a", "b"))
        assertNull(selection.state.value)

        selection.start("x")
        selection.selectAll(listOf("a", "b"))
        assertEquals(setOf("a", "b"), selection.state.value)
    }

    @Test
    fun clearEndsTheMode() {
        selection.start("a")
        selection.clear()
        assertNull(selection.state.value)
    }
}
