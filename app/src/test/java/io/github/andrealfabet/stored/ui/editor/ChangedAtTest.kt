package io.github.andrealfabet.stored.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Task 20.3: the time in "Versi N · diubah <tanggal, jam>" (REQ-13.11). */
class ChangedAtTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")

    private fun millis(at: LocalDateTime) = at.atZone(jakarta).toInstant().toEpochMilli()

    @Test
    fun formatsDayShortIndonesianMonthYearAnd24hTime() {
        assertEquals("16 Des 2026, 14:02", formatChangedAt(millis(LocalDateTime.of(2026, 12, 16, 14, 2)), jakarta))
    }

    @Test
    fun usesTheGivenZone() {
        val at = millis(LocalDateTime.of(2026, 1, 1, 6, 5))
        assertEquals("1 Jan 2026, 06:05", formatChangedAt(at, jakarta))
        assertEquals("31 Des 2025, 23:05", formatChangedAt(at, ZoneId.of("UTC")))
    }

    @Test
    fun monthsAreIndonesian() {
        assertEquals("3 Mei 2026, 09:00", formatChangedAt(millis(LocalDateTime.of(2026, 5, 3, 9, 0)), jakarta))
        assertEquals("3 Agu 2026, 09:00", formatChangedAt(millis(LocalDateTime.of(2026, 8, 3, 9, 0)), jakarta))
    }
}
