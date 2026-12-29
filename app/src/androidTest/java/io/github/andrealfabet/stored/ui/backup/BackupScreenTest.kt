package io.github.andrealfabet.stored.ui.backup

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.domain.ExportResult
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Task 29.3: the "Backup vault" screen (REQ-26.2 to REQ-26.8, REQ-31.1, REQ-31.4, REQ-31.5, REQ-31.7). */
@RunWith(AndroidJUnit4::class)
class BackupScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    private val events = mutableListOf<String>()
    private val exports = mutableListOf<Pair<String, String>>()
    private var result: ExportResult = ExportResult.Saved
    private var gate: CompletableDeferred<Unit>? = null

    /** What the picker answers: a URI, or null for "closed without choosing". */
    private var pickerAnswer: String? = URI
    private var backs = 0
    private var saved = 0
    private lateinit var dispatcher: OnBackPressedDispatcher

    private fun newViewModel() =
        BackupViewModel(
            isPin = { candidate ->
                val pin = String(candidate) == PIN
                candidate.fill('\u0000')
                pin
            },
            export = { uri, password ->
                gate?.await()
                exports += uri to String(password)
                password.fill('\u0000')
                result
            },
            today = { LocalDate.of(2026, 12, 23) },
        )

    private fun show(vm: BackupViewModel = newViewModel()): BackupViewModel {
        compose.setContent {
            dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            StoredTheme {
                BackupScreen(
                    vm,
                    onBack = { backs++ },
                    onSaved = { saved++ },
                    openPicker = { name ->
                        events += "picker $name"
                        vm.onPicked(pickerAnswer)
                    },
                    beforePicker = { events += "allow" },
                )
            }
        }
        return vm
    }

    private fun passwordField() = compose.onNodeWithContentDescription("Password backup")

    private fun repeatField() = compose.onNodeWithContentDescription("Ulangi password backup")

    private fun confirmBox() = compose.onNodeWithText(CONFIRM)

    private fun save() = compose.onNodeWithTag(BACKUP_SAVE_TAG)

    private fun pressSave() = save().performSemanticsAction(SemanticsActions.OnClick)

    private fun fill(
        password: String = PASSWORD,
        repeat: String = password,
        confirm: Boolean = true,
    ) {
        passwordField().performTextInput(password)
        repeatField().performTextInput(repeat)
        // Through the semantics action: right after typing the keyboard is still open and the column still scrolling,
        // so a tap by coordinates may land beside the box.
        if (confirm) confirmBox().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun editableText(label: String) =
        compose
            .onNodeWithContentDescription(label)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.EditableText)
            ?.text
            .orEmpty()

    @Test
    fun saveNeedsTwelveCharactersTheSameTwiceAndTheBox() {
        show()
        save().assertIsNotEnabled()
        fill(password = "elevenchars", confirm = true)
        save().assertIsNotEnabled()

        passwordField().performTextReplacement(PASSWORD)
        repeatField().performTextReplacement(PASSWORD + "x")
        save().assertIsNotEnabled()
        compose.onNodeWithText("Cocok").assertDoesNotExist()

        repeatField().performTextReplacement(PASSWORD)
        compose.onNodeWithText("Cocok").assertExists()
        save().assertIsEnabled()

        confirmBox().performSemanticsAction(SemanticsActions.OnClick)
        save().assertIsNotEnabled()
    }

    @Test
    fun confirmBoxIsOneCheckboxOfFortyEightDp() {
        show()
        confirmBox()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertHeightIsAtLeast(48.dp)
            .assertIsOff()
            .performClick()
            .assertIsOn()
    }

    @Test
    fun passwordsAreNotGivenToAccessibility() {
        show()
        fill()
        assertEquals("•".repeat(PASSWORD.length), editableText("Password backup"))
        assertEquals("•".repeat(PASSWORD.length), editableText("Ulangi password backup"))
    }

    @Test
    fun theSameAsThePinIsRefused() {
        show()
        fill(password = PIN)
        pressSave()
        compose.onNodeWithText("Password backup harus berbeda dari PIN.").assertExists()
        compose.runOnIdle {
            assertTrue(events.isEmpty())
            assertTrue(exports.isEmpty())
        }
    }

    @Test
    fun closingThePickerKeepsEverything() {
        pickerAnswer = null
        show()
        fill()
        pressSave()
        compose.runOnIdle {
            assertEquals(listOf("allow", "picker stored-backup-2026-12-23.stored"), events)
            assertTrue(exports.isEmpty())
        }
        assertEquals(PASSWORD.length, editableText("Password backup").length)
        save().assertIsEnabled()
    }

    @Test
    fun savedBackupGoesBackToSettings() {
        show()
        fill()
        pressSave()
        compose.waitUntil(5_000) { saved == 1 }
        compose.runOnIdle {
            assertEquals(listOf(URI to PASSWORD), exports)
            assertEquals("the vault is allowed to stay open before the picker opens", "allow", events.first())
        }
    }

    @Test
    fun failuresAreShownAndTheScreenStays() {
        result = ExportResult.Failed
        show()
        fill()
        pressSave()
        compose.onNodeWithText("Backup gagal dibuat. Coba lagi.").assertExists()
        save().assertIsEnabled()

        result = ExportResult.Unreadable
        pressSave()
        compose.onNodeWithText("Backup gagal: ada data yang tidak bisa dibaca.").assertExists()
        compose.runOnIdle { assertEquals(0, saved) }
    }

    @Test
    fun nothingCanBePressedWhileTheBackupIsWritten() {
        gate = CompletableDeferred()
        show()
        fill()
        pressSave()
        compose.onNodeWithText("Membuat backup…").assertExists()
        compose.onNodeWithContentDescription("Kembali").assertIsNotEnabled()
        save().assertIsNotEnabled()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.runOnIdle { assertEquals(0, backs) }

        checkNotNull(gate).complete(Unit)
        compose.waitUntil(5_000) { saved == 1 }
    }

    @Test
    fun kembaliLeavesWhenIdle() {
        show()
        compose.onNodeWithContentDescription("Kembali").performClick()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.runOnIdle { assertEquals(2, backs) }
    }

    @Test
    fun lockDropsTheScreenAndClearsThePasswords() {
        var state by mutableStateOf<SessionState>(SessionState.Unlocked)
        lateinit var vm: BackupViewModel
        compose.setContent {
            StoredTheme {
                StoredRoot(
                    state = state,
                    onboarding = {},
                    locked = { Text("Stored terkunci") },
                    unlocked = {
                        vm = viewModel { newViewModel() }
                        BackupScreen(vm, onBack = {}, onSaved = {}, openPicker = {})
                    },
                )
            }
        }
        fill()
        state = SessionState.Locked
        compose.onNodeWithText("Stored terkunci").assertExists()
        compose.onNodeWithText("Backup vault").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("", vm.password.text.toString())
            assertEquals("", vm.repeat.text.toString())
        }
    }

    private companion object {
        const val PASSWORD = "backup-rahasia-2026"
        const val PIN = "482913482913"
        const val URI = "content://docs/stored-backup-2026-12-23.stored"
        const val CONFIRM = "Saya sudah menyimpan password backup ini di tempat aman"
    }
}
