package io.github.andrealfabet.stored.ui.backup

import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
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
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.data.backup.DocumentInfo
import io.github.andrealfabet.stored.domain.HeaderCheck
import io.github.andrealfabet.stored.domain.ImportResult
import io.github.andrealfabet.stored.domain.OpenResult
import io.github.andrealfabet.stored.domain.OpenedBackup
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.editor.formatChangedAt
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Task 30.2: the "Import backup" screen, `ui-13` and `ui-14`, with fake documents and steps (REQ-28.1 to REQ-28.7,
 * REQ-29.1, REQ-29.2, REQ-29.7, REQ-31.1, REQ-31.4, REQ-31.7).
 */
@RunWith(AndroidJUnit4::class)
class ImportScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    private val events = mutableListOf<String>()
    private var header: HeaderCheck = HeaderCheck.Ok(FILE)

    /** What the picker answers each time it opens: a URI, or null for "closed without choosing". */
    private var pickerAnswer: String? = URI
    private var openGate: CompletableDeferred<Unit>? = null
    private val opened = mutableListOf<BackupPayload>()
    private var backs = 0
    private var imported = 0
    private lateinit var dispatcher: OnBackPressedDispatcher
    private lateinit var hostView: View

    private val steps =
        ImportSteps(
            readHeader = { header },
            fileInfo = { FILE },
            open = { _, password ->
                openGate?.await()
                val typed = String(password)
                password.fill('\u0000')
                events += "open"
                when (typed) {
                    PASSWORD -> OpenResult.Opened(OpenedBackup(payload().also { opened += it }))
                    CORRUPT -> OpenResult.Corrupt
                    else -> OpenResult.WrongPassword
                }
            },
            apply = { backup ->
                events += "apply"
                backup.wipe()
                ImportResult.Imported
            },
            currentEntries = { 128 },
        )

    private fun payload() =
        BackupPayload(
            CREATED_AT,
            "0.4.0",
            SortMode.AZ,
            List(3) { i ->
                BackupEntry(
                    "e$i",
                    1,
                    i.toLong(),
                    // Three entries, five versions: the summary shows two different counts.
                    List(if (i == 0) 3 else 1) { n ->
                        BackupVersion("v$i-$n", n + 1, 1, EntryFields("Mail $i", null, null), "pw".toByteArray(), null)
                    },
                )
            },
        )

    private fun show(vm: ImportViewModel = ImportViewModel(steps)): ImportViewModel {
        compose.setContent {
            dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            hostView = LocalView.current
            StoredTheme {
                ImportScreen(
                    vm,
                    onBack = { backs++ },
                    onImported = { imported++ },
                    openPicker = {
                        events += "picker"
                        vm.onPicked(pickerAnswer)
                    },
                    beforePicker = { events += "allow" },
                )
            }
        }
        return vm
    }

    private fun passwordField() = compose.onNodeWithContentDescription("Password backup")

    private fun openButton() = compose.onNodeWithTag(IMPORT_OPEN_TAG)

    private fun replaceButton() = compose.onNodeWithTag(IMPORT_REPLACE_TAG)

    private fun open(password: String) {
        passwordField().performTextReplacement(password)
        // Through the semantics action: with the keyboard open, a tap by coordinates may miss.
        openButton().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun awaitText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun thePickerOpensAtOnceAndClosingItLeaves() {
        pickerAnswer = null
        show()
        compose.waitUntil(5_000) { backs == 1 }
        assertEquals(listOf("allow", "picker"), events)
    }

    @Test
    fun validFileShowsItsCardAndThePasswordStep() {
        show()
        awaitText(FILE.name)
        compose.onNodeWithText("Ganti").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText(NOTE).assertExists()
        openButton().assertIsNotEnabled()
        passwordField().performTextInput("x")
        openButton().assertIsEnabled()
        // The typed text is not given to accessibility services (REQ-31.5).
        val shown =
            passwordField()
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsProperties.EditableText)
                ?.text
        assertEquals("•", shown)
    }

    @Test
    fun everyRefusedHeaderHasItsMessageAndNoPasswordField() {
        val messages =
            listOf(
                HeaderCheck.NotStored to "File ini bukan backup Stored.",
                HeaderCheck.Unsupported to "Versi file backup ini tidak didukung.",
                HeaderCheck.Unsafe to "File backup tidak bisa dibuka.",
            )
        var current by mutableStateOf<ImportViewModel?>(null)
        compose.setContent {
            StoredTheme {
                current?.let { vm -> ImportScreen(vm, onBack = {}, onImported = {}, openPicker = { vm.onPicked(URI) }) }
            }
        }
        for ((check, message) in messages) {
            header = check
            compose.runOnIdle { current = ImportViewModel(steps) }
            awaitText(message)
            passwordField().assertDoesNotExist()
            openButton().assertDoesNotExist()
        }
    }

    @Test
    fun wrongPasswordThenTheRightOne() {
        show()
        awaitText(FILE.name)
        open("salah-ketik-123")
        awaitText("Password salah atau file rusak.")
        open(PASSWORD)
        awaitText("File berhasil dibuka")
        compose.onNodeWithText("Password salah atau file rusak.").assertDoesNotExist()
    }

    @Test
    fun corruptFileIsSaid() {
        show()
        awaitText(FILE.name)
        open(CORRUPT)
        awaitText("File backup rusak dan tidak bisa diimport.")
        compose.runOnIdle { assertTrue("apply" !in events) }
    }

    @Test
    fun summaryShowsWhatTheFileHoldsAndWhatWillBeReplaced() {
        show()
        awaitText(FILE.name)
        open(PASSWORD)
        awaitText("File berhasil dibuka")
        compose.onNodeWithText(formatChangedAt(CREATED_AT)).assertExists()
        compose.onNodeWithText("Entri").assertExists()
        compose.onNodeWithText("3").assertExists()
        compose.onNodeWithText("5").assertExists()
        compose.onNodeWithText("Versi di riwayat").assertExists()
        compose
            .onNodeWithText("Vault saat ini (128 entri) akan diganti seluruhnya dengan isi backup ini.")
            .assertExists()
        compose.onNodeWithText(SNAPSHOT_NOTE).assertExists()
        replaceButton().assertHeightIsAtLeast(48.dp).assertIsEnabled()
        compose.onNodeWithText("Batal").assertExists()
    }

    @Test
    fun replaceIgnoresTouchesThroughOverlays() {
        show()
        awaitText(FILE.name)
        open(PASSWORD)
        awaitText("File berhasil dibuka")
        // REQ-29.7: the window ignores touches while another app's window covers it.
        compose.runOnIdle { assertTrue(hostView.filterTouchesWhenObscured) }
    }

    @Test
    fun batalAndKembaliChangeNothing() {
        show()
        awaitText(FILE.name)
        open(PASSWORD)
        awaitText("File berhasil dibuka")
        compose.onNodeWithText("Batal").performClick()
        compose.runOnIdle {
            assertEquals(1, backs)
            assertTrue("apply" !in events)
            assertTrue(opened.single().entries.all { e -> e.versions.all { v -> v.password.all { it == 0.toByte() } } })
        }

        compose.onNodeWithContentDescription("Kembali").performClick()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.runOnIdle {
            assertEquals(3, backs)
            assertTrue("apply" !in events)
        }
    }

    @Test
    fun nothingCanBePressedWhileTheFileOpens() {
        openGate = CompletableDeferred()
        show()
        awaitText(FILE.name)
        open(PASSWORD)
        awaitText("Membuka file…")
        compose.onNodeWithContentDescription("Kembali").assertIsNotEnabled()
        openButton().assertIsNotEnabled()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.runOnIdle { assertEquals(0, backs) }
        checkNotNull(openGate).complete(Unit)
        awaitText("File berhasil dibuka")
    }

    @Test
    fun replaceAppliesAndGoesToTheList() {
        show()
        awaitText(FILE.name)
        open(PASSWORD)
        awaitText("File berhasil dibuka")
        replaceButton().performClick()
        compose.waitUntil(5_000) { imported == 1 }
        compose.runOnIdle { assertEquals(listOf("allow", "picker", "open", "apply"), events) }
    }

    @Test
    fun lockDropsTheScreenAndWipesTheOpenedFile() {
        var state by mutableStateOf<SessionState>(SessionState.Unlocked)
        lateinit var vm: ImportViewModel
        compose.setContent {
            StoredTheme {
                StoredRoot(
                    state = state,
                    onboarding = {},
                    locked = { Text("Stored terkunci") },
                    unlocked = {
                        vm = viewModel { ImportViewModel(steps) }
                        ImportScreen(vm, onBack = {}, onImported = {}, openPicker = { vm.onPicked(URI) })
                    },
                )
            }
        }
        awaitText(FILE.name)
        open(PASSWORD)
        awaitText("File berhasil dibuka")
        state = SessionState.Locked
        compose.onNodeWithText("Stored terkunci").assertExists()
        compose.onNodeWithText("File berhasil dibuka").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("", vm.password.text.toString())
            assertTrue(opened.single().entries.all { e -> e.versions.all { v -> v.password.all { it == 0.toByte() } } })
        }
    }

    private companion object {
        const val URI = "content://docs/stored-backup-2026-12-01.stored"
        const val PASSWORD = "backup-rahasia-2026"
        const val CORRUPT = "rusak-tapi-benar"
        const val CREATED_AT = 1_764_599_400_000L
        const val NOTE = "Isi file baru dibaca setelah password benar. Belum ada yang berubah di vault Anda."
        const val SNAPSHOT_NOTE =
            "Sebelum import, Stored menyimpan snapshot terenkripsi dari vault saat ini, jadi import bisa dibatalkan " +
                "dari Pengaturan."
        val FILE = DocumentInfo("stored-backup-2026-12-01.stored", 48_000)
    }
}
