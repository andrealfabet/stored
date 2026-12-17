package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tokens must match the Fondasi sheet (ui-00) value for value (REQ-10.1). */
class DesignTokensTest {
    @Test
    fun colorsMatchSheet() {
        val expected =
            mapOf(
                "background" to 0xF5F5F2,
                "surface" to 0xFFFFFF,
                "ink" to 0x1B1B1F,
                "ink-2" to 0x4A4D55,
                "ink-3" to 0x666A73,
                "line" to 0xE3E3DE,
                "field" to 0xEBEBE6,
                "amber" to 0xF2C14E,
                "amber-tint" to 0xFCEFC7,
                "amber-ink" to 0x7A5600,
                "danger" to 0xB3261E,
                "danger-tint" to 0xFBE7E5,
                "success" to 0x1E6B45,
                "success-tint" to 0xE3F2E9,
            )
        val actual = StoredColors().swatches().associate { (name, color) -> name to (color.toArgb() and 0xFFFFFF) }
        assertEquals(expected, actual)
    }

    @Test
    fun typeScaleMatchesSheet() {
        val t = StoredTypography()
        val expected =
            listOf(
                Triple(t.display, 28, 34),
                Triple(t.title, 22, 28),
                Triple(t.bodyStrong, 16, 22),
                Triple(t.body, 15, 22),
                Triple(t.secondary, 14, 20),
                Triple(t.label, 13, 18),
            )
        for ((style, size, line) in expected) {
            assertEquals(size.sp, style.fontSize)
            assertEquals(line.sp, style.lineHeight)
        }
        assertEquals(StoredFonts.spaceGrotesk, t.display.fontFamily)
        assertEquals(StoredFonts.spaceGrotesk, t.pinDigit.fontFamily)
        assertEquals(FontWeight.Medium, t.pinDigit.fontWeight)
        assertEquals(28.sp, t.pinDigit.fontSize)
        assertEquals(StoredFonts.inter, t.body.fontFamily)
    }

    @Test
    fun materialSchemeUsesStoredTokensNotDefaults() {
        val c = StoredColors()
        val scheme = materialColors(c)
        assertEquals(c.amber, scheme.primary)
        assertEquals(c.ink, scheme.onPrimary)
        assertEquals(c.background, scheme.background)
        assertEquals(c.danger, scheme.error)
    }
}
