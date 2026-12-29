package io.github.andrealfabet.stored.ui.designsystem

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Task 10.3: input, delete, TalkBack labels, disabled state and the obscured-touch filter
 * (REQ-1.2, REQ-3.2, REQ-7.3, REQ-10.3).
 */
@RunWith(AndroidJUnit4::class)
class PinKeypadTest {
    @get:Rule
    val compose = storedComposeRule()

    private val buffer = PinBuffer()
    private var biometricTaps = 0
    private lateinit var hostView: View

    private fun setKeypad(
        digitsEnabled: Boolean = true,
        withBiometric: Boolean = true,
    ) {
        compose.setContent {
            hostView = LocalView.current
            var count by remember { mutableIntStateOf(0) }
            StoredTheme {
                Column {
                    PinDots(count)
                    PinKeypad(
                        onDigit = {
                            buffer.append(it)
                            count = buffer.length
                        },
                        onDelete = {
                            buffer.deleteLast()
                            count = buffer.length
                        },
                        digitsEnabled = digitsEnabled,
                        onBiometric = if (withBiometric) ({ biometricTaps++ }) else null,
                    )
                }
            }
        }
    }

    private fun dotsSay(text: String): SemanticsMatcher {
        val said = listOf(text)
        return SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, said)
    }

    @Test
    fun digitsAndDeleteFillTheBufferAndDots() {
        setKeypad()
        for (d in "4829") compose.onNodeWithTag("pin_key_$d").performClick()
        compose.onNodeWithContentDescription("Hapus digit").performClick()
        assertArrayEquals("482".toCharArray(), buffer.copy())
        compose.onNodeWithTag("pin_dots").assert(dotsSay("3 digit dimasukkan"))
    }

    @Test
    fun dotsAnnounceCountNeverDigits() {
        setKeypad()
        compose.onNodeWithTag("pin_dots").assert(dotsSay("Belum ada digit"))
        compose.onNodeWithTag("pin_key_7").performClick()
        val node = compose.onNodeWithTag("pin_dots").fetchSemanticsNode()
        val said = node.config[SemanticsProperties.ContentDescription].joinToString()
        assertFalse("dots must not speak the digit", said.contains('7'))
        compose.onNodeWithTag("pin_dots").assert(dotsSay("1 digit dimasukkan"))
    }

    @Test
    fun keysHaveLabelsAndAreSeventySixDp() {
        setKeypad()
        compose.onNodeWithContentDescription("Buka dengan sidik jari").assertHeightIsEqualTo(76.dp).performClick()
        compose.onNodeWithContentDescription("Hapus digit").assertHeightIsEqualTo(76.dp)
        for (d in '0'..'9') compose.onNodeWithTag("pin_key_$d").assertHeightIsEqualTo(76.dp)
        assertTrue(biometricTaps == 1)
    }

    @Test
    fun cooldownDisablesDigitsButNotFingerprint() {
        setKeypad(digitsEnabled = false)
        for (d in '0'..'9') compose.onNodeWithTag("pin_key_$d").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Hapus digit").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Buka dengan sidik jari").assertIsEnabled().performClick()
        compose.onNodeWithTag("pin_key_5").performClick()
        assertTrue(buffer.length == 0)
        assertTrue(biometricTaps == 1)
    }

    @Test
    fun noBiometricKeyWhenUnavailable() {
        setKeypad(withBiometric = false)
        compose.onNodeWithContentDescription("Buka dengan sidik jari").assertDoesNotExist()
    }

    @Test
    fun windowFiltersObscuredTouchesOnlyWhileKeypadIsShown() {
        var show by mutableStateOf(true)
        compose.setContent {
            hostView = LocalView.current
            StoredTheme { if (show) PinKeypad(onDigit = {}, onDelete = {}) }
        }
        compose.runOnIdle { assertTrue(hostView.filterTouchesWhenObscured) }
        show = false
        compose.runOnIdle { assertFalse(hostView.filterTouchesWhenObscured) }
    }
}
