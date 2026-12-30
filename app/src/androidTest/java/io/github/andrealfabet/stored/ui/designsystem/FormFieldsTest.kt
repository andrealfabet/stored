package io.github.andrealfabet.stored.ui.designsystem

import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 20.1: password field and keyboard flags (REQ-13.4, REQ-13.5, ADR-16). */
@RunWith(AndroidJUnit4::class)
class FormFieldsTest {
    @get:Rule
    val compose = storedComposeRule()

    private lateinit var view: View
    private val password = TextFieldState(SECRET)
    private val title = TextFieldState("Spotify")

    private fun setContent() {
        compose.setContent {
            view = LocalView.current
            StoredTheme {
                Column {
                    StoredFormTextField(title, TITLE)
                    StoredSecureTextField(password, PASSWORD)
                }
            }
        }
    }

    /** Focuses the field labelled [label] and returns the EditorInfo the keyboard would receive. */
    private fun editorInfoOf(label: String): EditorInfo {
        compose.onNodeWithContentDescription(label).performClick()
        compose.waitForIdle()
        val info = EditorInfo()
        compose.runOnIdle { view.onCreateInputConnection(info) }
        return info
    }

    /** The text as drawn on screen, which is obfuscated while the password is hidden. */
    private fun shownText(): String {
        val node = compose.onNodeWithContentDescription(PASSWORD).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts
            .single()
            .layoutInput.text.text
    }

    @Test
    fun passwordFieldAsksForPasswordKeyboardWithoutLearning() {
        setContent()
        val info = editorInfoOf(PASSWORD)
        assertTrue(info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        assertEquals(InputType.TYPE_CLASS_TEXT, info.inputType and InputType.TYPE_MASK_CLASS)
        assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, info.inputType and InputType.TYPE_MASK_VARIATION)
        assertEquals(0, info.inputType and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
    }

    @Test
    fun otherFormFieldsAlsoAskForNoLearning() {
        setContent()
        val info = editorInfoOf(TITLE)
        assertTrue(info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
    }

    @Test
    fun passwordIsHiddenUntilEyeIsOn() {
        setContent()
        assertNotEquals(SECRET, shownText())

        compose.onNodeWithContentDescription(SHOW).performClick()
        assertEquals(SECRET, shownText())

        compose.onNodeWithContentDescription(HIDE).performClick()
        assertNotEquals(SECRET, shownText())
        compose.onNodeWithContentDescription(SHOW).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    /** What an accessibility service gets for the password field: the node the platform builds for it. */
    private fun accessibilityText(): String {
        val id = compose.onNodeWithContentDescription(PASSWORD).fetchSemanticsNode().id
        var text = ""
        compose.runOnIdle {
            val info = view.accessibilityNodeProvider.createAccessibilityNodeInfo(id)
            text = info?.text?.toString().orEmpty()
        }
        return text
    }

    @Test
    fun hiddenPasswordIsNotGivenToAccessibility() {
        setContent()
        val hidden = accessibilityText()
        assertTrue("STR-26: $hidden", SECRET !in hidden)
        assertEquals("one bullet per character", SECRET.length, hidden.length)

        compose.onNodeWithContentDescription(SHOW).performClick()
        assertEquals("shown on request, for TalkBack users (REQ-15.9)", SECRET, accessibilityText())

        compose.onNodeWithContentDescription(HIDE).performClick()
        assertTrue(SECRET !in accessibilityText())
    }

    private companion object {
        const val SECRET = "rahasia-9"
        const val TITLE = "Judul"
        const val PASSWORD = "Password"
        const val SHOW = "Tampilkan password"
        const val HIDE = "Sembunyikan password"
    }
}
