package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 35.3: a failure that appears on screen is announced by TalkBack (REQ-35.3). */
@RunWith(AndroidJUnit4::class)
class FailureMessagesTest {
    @get:Rule
    val compose = storedComposeRule()

    private val announced = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    @Test
    fun fieldErrorIsAnnouncedAndBelongsToTheField() {
        compose.setContent {
            StoredTheme { StoredSecureTextField(TextFieldState("palsu"), "Password backup", error = MESSAGE) }
        }
        compose.onNodeWithText(MESSAGE).assert(announced)
        compose
            .onNodeWithContentDescription("Password backup")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, MESSAGE))
    }

    @Test
    fun failureNoteIsAnnounced() {
        compose.setContent { StoredTheme { WarningNote(MESSAGE, tone = NoteTone.Danger) } }
        compose.onNode(announced and hasAnyDescendant(hasText(MESSAGE))).assertExists()
    }

    /** Text that is there from the start is read in its place, not over the screen's title. */
    @Test
    fun ordinaryWarningIsNotAnnounced() {
        compose.setContent { StoredTheme { WarningNote(MESSAGE) } }
        compose.onNode(announced).assertDoesNotExist()
    }

    private companion object {
        const val MESSAGE = "Password salah atau file rusak."
    }
}
