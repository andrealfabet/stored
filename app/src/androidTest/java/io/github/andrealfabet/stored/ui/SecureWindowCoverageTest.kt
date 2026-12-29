package io.github.andrealfabet.stored.ui

import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.andrealfabet.stored.MainActivity
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.editor.EntryEditorScreen
import io.github.andrealfabet.stored.ui.editor.EntryEditorViewModel
import io.github.andrealfabet.stored.ui.settings.ChoiceSheet
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsActions
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsScreen
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsUiState
import io.github.andrealfabet.stored.ui.settings.UndoImportDialog
import io.github.andrealfabet.stored.ui.vault.ConfirmDeleteSelected
import io.github.andrealfabet.stored.ui.vault.EntryListRow
import io.github.andrealfabet.stored.ui.vault.RevealPasswordDialog
import io.github.andrealfabet.stored.ui.vault.SortSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy

/**
 * Task 34.3: every window the app can open has FLAG_SECURE, over the real MainActivity (REQ-34.4, REQ-7.1, REQ-7.2).
 * The build writes the functions that open a window to secure-windows.txt; each needs a line in [catalogue], so a new
 * dialog, popup or sheet cannot ship without being checked here.
 */
@RunWith(AndroidJUnit4::class)
class SecureWindowCoverageTest {
    @get:Rule
    val compose = storedAndroidComposeRule<MainActivity>()

    /** A private dialog is shown through the screen that owns it. */
    private val catalogue: Map<String, @Composable () -> Unit> =
        mapOf(
            "ChoiceSheet.kt ChoiceSheet" to {
                ChoiceSheet("Pilihan", listOf(1), 1, label = { R.string.settings }, tag = { "$it" }, onChosen = {}) {}
            },
            "EntryEditorScreen.kt ConfirmDialog" to { EntryEditorScreen(editorAskingToDiscard, onExit = {}) },
            "RevealPasswordDialog.kt RevealPasswordDialog" to {
                RevealPasswordDialog(row, read = { "palsu".toCharArray() }, onCopy = {}, onClose = {})
            },
            "SecuritySettingsScreen.kt WipeAfterTenDialog" to {
                SecuritySettingsScreen(SecuritySettingsUiState(wipeConfirmationPending = true), noActions, {}, {})
            },
            "SelectionUi.kt ConfirmDeleteSelected" to { ConfirmDeleteSelected(2, onConfirm = {}, onDismiss = {}) },
            "SortUi.kt SortSheet" to { SortSheet(SortMode.AZ, onChoose = {}, onDismiss = {}) },
            "UndoImportUi.kt UndoImportDialog" to { UndoImportDialog(since = 0, onConfirm = {}, onDismiss = {}) },
        )

    private val row = EntryListRow("1", "Contoh", "contoh.id", username = "budi", initial = "C", tint = 1)

    private val editorAskingToDiscard by lazy {
        EntryEditorViewModel(null, versions = { FakeEntryVersions() }, clipboard = {}, delete = {}).apply {
            title.setTextAndPlaceCursorAtEnd("Contoh")
            onBack()
        }
    }

    private val noActions =
        Proxy.newProxyInstance(
            SecuritySettingsActions::class.java.classLoader,
            arrayOf(SecuritySettingsActions::class.java),
        ) { _, _, _ -> null } as SecuritySettingsActions

    private fun windowsInCode(): List<String> =
        InstrumentationRegistry
            .getInstrumentation()
            .context.assets
            .open("secure-windows.txt")
            .bufferedReader()
            .use { it.readLines() }
            .filter { it.isNotBlank() }

    /** For every window of this process, whether it has FLAG_SECURE. */
    private fun windowsAreSecure(): List<Boolean> =
        compose.runOnUiThread {
            WindowInspector.getGlobalWindowViews().map {
                val params = it.layoutParams as WindowManager.LayoutParams
                params.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            }
        }

    @Test
    fun catalogueMatchesTheCode() {
        assertEquals(windowsInCode().toSet(), catalogue.keys)
    }

    @Test
    fun everyWindowIsSecure() {
        var shown by mutableStateOf<String?>(null)
        compose.runOnUiThread {
            compose.activity.setContent {
                StoredTheme { key(shown) { shown?.let { catalogue.getValue(it)() } } }
            }
        }
        compose.waitForIdle()
        assertEquals("the activity", listOf(true), windowsAreSecure())

        for (name in catalogue.keys) {
            compose.runOnUiThread { shown = name }
            compose.waitForIdle()
            assertEquals("$name and the activity", listOf(true, true), windowsAreSecure())
            compose.runOnUiThread { shown = null }
            compose.waitUntil(TIMEOUT_MILLIS) { windowsAreSecure().size == 1 }
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
