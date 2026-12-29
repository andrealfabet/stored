package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Text colours on the backgrounds they are used on reach 4.5:1 (REQ-35.1). Text fields rely on this test: the
 * on-screen check cannot read their text colour (see A11yExceptions in androidTest).
 */
class StoredColorsContrastTest {
    private val c = StoredColors()

    private fun ratio(
        a: Color,
        b: Color,
    ): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun assertReadable(
        name: String,
        text: Color,
        background: Color,
    ) = ratio(text, background).let { assertTrue("$name is $it:1", it >= 4.5f) }

    @Test
    fun textFieldColoursAreReadable() {
        assertReadable("form field text", c.ink, c.surface)
        assertReadable("search text", c.ink, c.field)
        assertReadable("search hint", c.ink3, c.field)
        assertReadable("field label", c.ink2, c.background)
        assertReadable("field note", c.ink3, c.background)
        assertReadable("field error", c.danger, c.background)
    }
}
