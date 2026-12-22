package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 21.4: the pure parts of the "Lihat password" popup (REQ-15.2, REQ-15.3, REQ-14.4). */
class RevealModelTest {
    @Test
    fun charactersFallInFourClasses() {
        assertEquals(CharClass.Upper, charClassOf('Q'))
        assertEquals(CharClass.Lower, charClassOf('k'))
        assertEquals(CharClass.Digit, charClassOf('7'))
        listOf('#', '!', ' ', '-', '_').forEach { assertEquals(CharClass.Symbol, charClassOf(it)) }
        assertEquals(CharClass.Upper, charClassOf('É'))
        assertEquals(CharClass.Lower, charClassOf('ß'))
    }

    @Test
    fun groupsOfFourNumberedByPosition() {
        assertEquals(listOf(0..3, 4..7, 8..11), revealGroups(12))
        assertEquals(listOf(0..3, 4..7, 8..9), revealGroups(10))
        assertEquals(listOf(0..2), revealGroups(3))
        assertTrue(revealGroups(0).isEmpty())
    }

    @Test
    fun readForRevealMapsEveryOutcome() =
        runTest {
            val store = FakeEntryVersions()
            val id = store.create(EntryFields("GitHub", null, null), "k7#Q".toCharArray())

            val ok = store.readForReveal(id) as PasswordRead.Ok
            assertArrayEquals("k7#Q".toCharArray(), ok.chars)
            assertNull(store.readForReveal("missing"))

            store.tampered += id
            assertEquals(PasswordRead.Failed, store.readForReveal(id))

            store.locked = true
            assertNull(store.readForReveal(id))
        }
}
