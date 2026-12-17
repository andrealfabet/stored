package io.github.andrealfabet.stored.ui.designsystem

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinBufferTest {
    private fun PinBuffer.type(text: String) = text.forEach { append(it) }

    @Test
    fun appendDeleteAndCopy() {
        val b = PinBuffer()
        b.type("4829")
        b.deleteLast()
        assertEquals(3, b.length)
        assertArrayEquals("482".toCharArray(), b.copy())
    }

    @Test
    fun rejectsNonDigitsAndStopsAtSixteen() {
        val b = PinBuffer()
        assertFalse(b.append('a'))
        b.type("12345678901234567890")
        assertEquals(PinBuffer.MAX_LENGTH, b.length)
        assertFalse(b.append('1'))
    }

    @Test
    fun deleteOnEmptyIsHarmless() {
        val b = PinBuffer()
        b.deleteLast()
        assertEquals(0, b.length)
    }

    @Test
    fun wipeZeroesEverySlot() {
        val b = PinBuffer()
        b.type("48291375")
        b.wipe()
        assertTrue(b.isWiped())
    }

    @Test
    fun deletedDigitIsZeroed() {
        val b = PinBuffer()
        b.type("7")
        b.deleteLast()
        assertTrue(b.isWiped())
    }

    @Test
    fun contentEquals() {
        val a = PinBuffer().apply { type("482913") }
        assertTrue(a.contentEquals(PinBuffer().apply { type("482913") }))
        assertFalse(a.contentEquals(PinBuffer().apply { type("482914") }))
        assertFalse(a.contentEquals(PinBuffer().apply { type("4829130") }))
    }
}
