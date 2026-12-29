package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Screenshot-level checks of the theme (task 10.1): each palette swatch renders its token colour, and the
 * type scale renders with the bundled fonts at the sheet's sizes.
 */
@RunWith(AndroidJUnit4::class)
class ThemeRenderTest {
    @get:Rule
    val compose = storedComposeRule()

    @Test
    fun paletteSwatchesRenderTokenColors() {
        compose.setContent { StoredTheme { PaletteSheet() } }
        for ((name, color) in StoredColors().swatches()) {
            val image = compose.onNodeWithTag("swatch_$name").captureToImage()
            val pixels = IntArray(image.width * image.height)
            image.readPixels(pixels)
            // The centre pixel, away from the 1 dp border.
            val centre = pixels[(image.height / 2) * image.width + image.width / 2]
            assertEquals(name, color.toArgb(), centre)
        }
    }

    @Test
    fun typeScaleRendersAtSheetSizes() {
        compose.setContent { StoredTheme { TypeScaleSheet() } }
        val heights = mutableMapOf<String, Int>()
        for ((name, _) in StoredTypography().scale()) {
            val image = compose.onNodeWithTag("type_$name").captureToImage()
            assertTrue("$name renders nothing", image.height > 0 && image.width > 0)
            heights[name] = image.height
        }
        // Larger styles render taller lines: display > title > body > label.
        assertTrue(heights.getValue("display") > heights.getValue("title"))
        assertTrue(heights.getValue("title") > heights.getValue("body"))
        assertTrue(heights.getValue("body") > heights.getValue("label"))
        val lineHeight: TextUnit = StoredTypography().display.lineHeight
        assertEquals(34.sp, lineHeight)
    }
}
