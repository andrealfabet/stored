package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 10.2: roles, TalkBack labels and 48 dp targets (REQ-10.3, REQ-10.4). */
@RunWith(AndroidJUnit4::class)
class ComponentsTest {
    @get:Rule
    val compose = storedComposeRule()

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun everyButtonVariantIsAButtonAtLeast56dpTall() {
        var clicks = 0
        compose.setContent {
            StoredTheme {
                Column {
                    for (v in ButtonVariant.entries) StoredButton("B-${v.name}", { clicks++ }, variant = v)
                }
            }
        }
        for (v in ButtonVariant.entries) {
            compose
                .onNodeWithText("B-${v.name}", useUnmergedTree = false)
                .assert(hasRole(Role.Button))
                .assertHasClickAction()
                .assertHeightIsAtLeast(56.dp)
                .assertWidthIsAtLeast(48.dp)
                .performClick()
        }
        assertEquals(ButtonVariant.entries.size, clicks)
    }

    @Test
    fun disabledButtonIsAnnouncedDisabledAndIgnoresTaps() {
        var clicks = 0
        compose.setContent { StoredTheme { StoredButton("Lanjut", { clicks++ }, enabled = false) } }
        compose.onNodeWithText("Lanjut").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun iconButtonHasLabelAnd48dpTarget() {
        compose.setContent { StoredTheme { StoredIconButton(StoredIcons.Copy, "Salin", {}) } }
        compose
            .onNodeWithContentDescription("Salin")
            .assert(hasRole(Role.Button))
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
    }

    @Test
    fun switchIsASwitchWithStateAndTarget() {
        var checked = false
        compose.setContent {
            StoredTheme {
                val state = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                StoredSwitch(state.value, {
                    state.value = it
                    checked = it
                }, "Buka dengan sidik jari")
            }
        }
        val node = compose.onNodeWithContentDescription("Buka dengan sidik jari")
        node
            .assert(hasRole(Role.Switch))
            .assertIsOff()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
        node.performClick()
        node.assertIsOn()
        assertEquals(true, checked)
    }

    @Test
    fun fieldHasLabelAndAnnouncesError() {
        compose.setContent {
            StoredTheme {
                StoredTextField("salah", {}, "Password backup", password = true, errorText = ERROR)
            }
        }
        compose
            .onNodeWithContentDescription("Password backup")
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, ERROR))
        compose.onNodeWithText(ERROR).assertExists()
    }

    @Test
    fun snackbarActionIsAButtonAndNoteShowsText() {
        var undone = false
        compose.setContent {
            StoredTheme {
                Column {
                    StoredSnackbar("Spotify dihapus", actionLabel = "Urungkan", onAction = { undone = true })
                    WarningNote("Password backup tidak bisa dipulihkan.")
                }
            }
        }
        compose.onNodeWithText("Spotify dihapus").assertExists()
        compose.onNodeWithText("Urungkan").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(true, undone)
        compose.onNodeWithText("Password backup tidak bisa dipulihkan.").assertExists()
    }
}

private const val ERROR = "Password salah atau file rusak."
