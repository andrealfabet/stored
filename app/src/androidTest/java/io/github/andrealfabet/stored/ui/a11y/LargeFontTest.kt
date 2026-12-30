package io.github.andrealfabet.stored.ui.a11y

import android.content.res.Configuration
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.data.backup.DocumentInfo
import io.github.andrealfabet.stored.domain.ExportResult
import io.github.andrealfabet.stored.domain.HeaderCheck
import io.github.andrealfabet.stored.domain.ImportResult
import io.github.andrealfabet.stored.domain.OpenResult
import io.github.andrealfabet.stored.domain.OpenedBackup
import io.github.andrealfabet.stored.domain.ReadHistory
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.ui.about.AboutScreen
import io.github.andrealfabet.stored.ui.about.AboutUiState
import io.github.andrealfabet.stored.ui.about.AppVersion
import io.github.andrealfabet.stored.ui.about.LicenseGroup
import io.github.andrealfabet.stored.ui.about.licenseToggleTag
import io.github.andrealfabet.stored.ui.backup.BackupScreen
import io.github.andrealfabet.stored.ui.backup.BackupViewModel
import io.github.andrealfabet.stored.ui.backup.IMPORT_OPEN_TAG
import io.github.andrealfabet.stored.ui.backup.IMPORT_REPLACE_TAG
import io.github.andrealfabet.stored.ui.backup.ImportScreen
import io.github.andrealfabet.stored.ui.backup.ImportSteps
import io.github.andrealfabet.stored.ui.backup.ImportViewModel
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.editor.EntryEditorScreen
import io.github.andrealfabet.stored.ui.editor.EntryEditorViewModel
import io.github.andrealfabet.stored.ui.history.HISTORY_CARD_TAG
import io.github.andrealfabet.stored.ui.history.HistoryScreen
import io.github.andrealfabet.stored.ui.history.HistoryViewModel
import io.github.andrealfabet.stored.ui.lock.LockScreen
import io.github.andrealfabet.stored.ui.lock.LockUiState
import io.github.andrealfabet.stored.ui.onboarding.BiometricOfferScreen
import io.github.andrealfabet.stored.ui.onboarding.BiometricOfferState
import io.github.andrealfabet.stored.ui.onboarding.CreatePinScreen
import io.github.andrealfabet.stored.ui.onboarding.CreatePinUiState
import io.github.andrealfabet.stored.ui.settings.ChangePinScreen
import io.github.andrealfabet.stored.ui.settings.ChangePinUiState
import io.github.andrealfabet.stored.ui.settings.ChoiceSheet
import io.github.andrealfabet.stored.ui.settings.DataActions
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsActions
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsScreen
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsUiState
import io.github.andrealfabet.stored.ui.settings.UndoImportAction
import io.github.andrealfabet.stored.ui.settings.UndoImportDialog
import io.github.andrealfabet.stored.ui.vault.ConfirmDeleteSelected
import io.github.andrealfabet.stored.ui.vault.EmptyVaultScreen
import io.github.andrealfabet.stored.ui.vault.EntryListRow
import io.github.andrealfabet.stored.ui.vault.EntryListScreen
import io.github.andrealfabet.stored.ui.vault.EntryListUiState
import io.github.andrealfabet.stored.ui.vault.RevealPasswordDialog
import io.github.andrealfabet.stored.ui.vault.SelectionUi
import io.github.andrealfabet.stored.ui.vault.SortSheet
import io.github.andrealfabet.stored.ui.vault.UndoDelete
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import java.time.LocalDate

/**
 * Task 35.2: every screen and dialog of design.md section 6 at the system's 200% font size (REQ-35.2). Every
 * clickable element can be scrolled to, is shown whole and is at least 48 dp; no text is cut off.
 */
@RunWith(AndroidJUnit4::class)
class LargeFontTest {
    @get:Rule
    val compose = storedComposeRule()

    /**
     * Through the activity's own configuration and not DeviceConfigurationOverride: a dialog is a window with its
     * own density, which that override does not reach.
     */
    @Before
    fun setLargeFont() {
        normalFontScale = compose.activity.resources.configuration.fontScale
        setFontScale(FONT_SCALE)
    }

    /** The resources are shared by the whole process, so later tests would run at 200% too. */
    @After
    fun restoreFont() = setFontScale(normalFontScale)

    private var normalFontScale = 1f

    @Suppress("DEPRECATION")
    private fun setFontScale(scale: Float) =
        compose.runOnUiThread {
            val resources = compose.activity.resources
            val config = Configuration(resources.configuration).apply { fontScale = scale }
            resources.updateConfiguration(config, resources.displayMetrics)
        }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { StoredTheme(content) }
        compose.waitForIdle()
    }

    private fun check(content: @Composable () -> Unit) {
        show(content)
        assertUsable()
    }

    private fun assertUsable() {
        val clickable = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)
        val texts = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        val problems = problemsOf(clickable, ::actionProblem) + problemsOf(texts, ::textProblem)
        assertEquals("", problems.joinToString("\n"))
    }

    private fun problemsOf(
        matcher: SemanticsMatcher,
        problem: (SemanticsNodeInteraction) -> String?,
    ): List<String> {
        val nodes = compose.onAllNodes(matcher, useUnmergedTree = true)
        return nodes.fetchSemanticsNodes().indices.mapNotNull { problem(nodes[it]) }
    }

    /** Null when the element can be brought on screen whole, with a 48 dp target. */
    private fun actionProblem(interaction: SemanticsNodeInteraction): String? {
        val before = interaction.fetchSemanticsNode()
        if (A11yExceptions.isRolelessAllowed(before)) return null
        if (before.hasScrollableParent()) interaction.performScrollTo()
        val node = interaction.fetchSemanticsNode()
        val shown = node.boundsInRoot.size
        val whole = node.size.toSize()
        val minimum = with(node.layoutInfo.density) { MIN_TOUCH_DP * density } - 1
        val cut = shown.width < whole.width - 1 || shown.height < whole.height - 1
        val small = node.touchBoundsInRoot.let { it.width < minimum || it.height < minimum }
        return "${node.name()} is cut off or too small: $shown of $whole".takeIf { cut || small }
    }

    /** Null when the text is laid out at 200% and fits. */
    private fun textProblem(interaction: SemanticsNodeInteraction): String? {
        val node = interaction.fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.runOnUiThread {
            node.config
                .getOrNull(SemanticsActions.GetTextLayoutResult)
                ?.action
                ?.invoke(layouts)
        }
        val layout = layouts.firstOrNull() ?: return null
        val input = layout.layoutInput
        val text = input.text.text
        val broken = (0 until layout.lineCount - 1).any { text.isInsideWord(layout.getLineEnd(it)) }
        return when {
            input.density.fontScale != FONT_SCALE -> "${node.name()} is not at 200%"

            // Shortened with an ellipsis on purpose, or a field that scrolls sideways.
            input.overflow == TextOverflow.Ellipsis || SemanticsActions.SetText in node.config -> null

            layout.isCut() -> "${node.name()} is cut off: ${layout.size} of ${layout.multiParagraph.height}"

            broken -> "${node.name()} breaks inside a word"

            else -> null
        }
    }

    /** `hasVisualOverflow` is also true for a fraction of a pixel, so the sizes are compared here. */
    private fun TextLayoutResult.isCut(): Boolean {
        val widest = (0 until lineCount).maxOf { getLineRight(it) - getLineLeft(it) }
        return multiParagraph.didExceedMaxLines || multiParagraph.height > size.height + 1 || widest > size.width + 1
    }

    private fun String.isInsideWord(at: Int) = at in 1 until length && this[at - 1].isLetter() && this[at].isLetter()

    private fun SemanticsNode.hasScrollableParent(): Boolean {
        val parents = generateSequence(parent) { it.parent }
        return parents.any { SemanticsActions.ScrollBy in it.config }
    }

    private fun SemanticsNode.name() =
        config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.TestTag)
            ?: "node $id"

    @Test
    fun createPin() = check { CreatePinScreen(CreatePinUiState(digitCount = 12), {}, {}, {}) }

    @Test
    fun confirmPin() =
        check {
            val state = CreatePinUiState(CreatePinUiState.Step.Confirm, digitCount = 0, mismatch = true)
            CreatePinScreen(state, {}, {}, {})
        }

    @Test
    fun biometricOffer() = check { BiometricOfferScreen(BiometricOfferState.Offer, {}, {}) }

    @Test
    fun lock() =
        check {
            LockScreen(
                LockUiState(
                    LockUiState.Status.Idle,
                    pinLength = 12,
                    biometricEnabled = true,
                    notice = LockUiState.Notice.BiometricChanged,
                ),
                {},
                {},
            )
        }

    @Test
    fun lockDuringCooldown() =
        check {
            LockScreen(
                LockUiState(
                    LockUiState.Status.Cooldown,
                    pinLength = 6,
                    cooldownRemainingMillis = 30_000,
                    failedAttempts = 5,
                    biometricEnabled = true,
                ),
                {},
                {},
            )
        }

    @Test
    fun emptyVault() = check { EmptyVaultScreen({}, {}) }

    private val rows =
        List(3) { EntryListRow("$it", "Contoh $it", "contoh$it.example", username = "budi", initial = "C", tint = it) }

    @Composable
    private fun EntryList(
        selection: SelectionUi? = null,
        undo: UndoDelete? = null,
    ) = EntryListScreen(
        EntryListUiState.Content(rows),
        rememberTextFieldState(),
        onAddEntry = {},
        onSettings = {},
        copiedId = "1",
        undo = undo,
        selection = selection,
    )

    @Test
    fun entryList() = check { EntryList() }

    @Test
    fun entryListWithUrungkan() = check { EntryList(undo = UndoDelete(listOf("9"), "Contoh 9")) }

    @Test
    fun selectMode() = check { EntryList(selection = SelectionUi(setOf("0", "1"), {}, {}, {})) }

    @Test
    fun sortSheet() = checkSheet { SortSheet(SortMode.AZ, {}, {}) }

    @Test
    fun choiceSheet() =
        checkSheet {
            ChoiceSheet("Kunci otomatis", List(5) { it }, 1, { R.string.settings_auto_lock }, { "option_$it" }, {}, {})
        }

    /** A sheet taller than half the screen opens half way; the user pulls it up. */
    private fun checkSheet(content: @Composable () -> Unit) {
        show(content)
        val expand = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
        if (compose.onAllNodes(expand).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNode(expand).performSemanticsAction(SemanticsActions.Expand)
            compose.waitForIdle()
        }
        assertUsable()
    }

    @Test
    fun revealPassword() {
        show { RevealPasswordDialog(rows[0], read = { "Zq7#Palsu-91xWm!kP3dLongPalsu8".toCharArray() }, {}, {}) }
        assertUsable()
    }

    @Test
    fun confirmDeleteSelected() = check { ConfirmDeleteSelected(12, {}, {}) }

    @Test
    fun undoImportDialog() = check { UndoImportDialog(since = CREATED_AT, {}, {}) }

    private val store = FakeEntryVersions()

    private fun seed(): String =
        runBlocking {
            val id = store.create(EntryFields("GitHub", "github.com", "budi-dev"), "palsu-1".toCharArray())
            store.newVersion(id, EntryFields("GitHub", null, "dev.budi"), "palsu-2".toCharArray())
            id
        }

    private fun editor(id: String?) = EntryEditorViewModel(id, versions = { store }, clipboard = {}, delete = {})

    @Test
    fun addEntry() = check { EntryEditorScreen(editor(null), onExit = {}) }

    @Test
    fun editEntry() {
        val vm = editor(seed())
        show { EntryEditorScreen(vm, onExit = {}) }
        compose.waitUntil(TIMEOUT_MILLIS) { vm.current != null }
        assertUsable()
    }

    @Test
    fun discardChangesDialog() {
        val vm = editor(null)
        show { EntryEditorScreen(vm, onExit = {}) }
        compose.onNodeWithContentDescription("Judul").performTextReplacement("Contoh")
        compose.runOnUiThread { vm.onBack() }
        compose.waitForIdle()
        assertUsable()
    }

    @Test
    fun history() {
        val vm = HistoryViewModel(ReadHistory(store)(seed()))
        show { HistoryScreen(vm, onBack = {}, onGone = {}) }
        compose.waitUntil(TIMEOUT_MILLIS) {
            compose.onAllNodes(hasTestTag(HISTORY_CARD_TAG)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Pulihkan versi 1"))
        assertUsable()
    }

    private val noActions =
        Proxy.newProxyInstance(
            SecuritySettingsActions::class.java.classLoader,
            arrayOf(SecuritySettingsActions::class.java),
        ) { _, _, _ -> null } as SecuritySettingsActions

    @Test
    fun settings() =
        check {
            val data = DataActions(onBackup = {}, onImport = {}, undoImport = UndoImportAction(CREATED_AT) {})
            SecuritySettingsScreen(SecuritySettingsUiState(loaded = true), noActions, {}, {}, data, onAbout = {})
        }

    @Test
    fun about() {
        val text = "Permission is hereby granted, free of charge, to any person.\n\nThe software is provided as is."
        val group = LicenseGroup("mit", "Bouncy Castle License (MIT)", listOf("org.example:library 1.0"), text)
        show { AboutScreen(AboutUiState.Ready(AppVersion("1.0.0", 10_000), listOf(group)), onBack = {}) }
        assertUsable()
        compose.onNodeWithTag(licenseToggleTag("mit")).performScrollTo().performClick()
        assertUsable()
    }

    @Test
    fun wipeDialog() =
        check {
            SecuritySettingsScreen(SecuritySettingsUiState(wipeConfirmationPending = true), noActions, {}, {})
        }

    @Test
    fun changePinOld() =
        check {
            val state =
                ChangePinUiState(
                    ChangePinUiState.Step.OldPin,
                    oldPinLength = 12,
                    message = ChangePinUiState.Message.Cooldown,
                    cooldownRemainingMillis = 30_000,
                    failedAttempts = 5,
                )
            ChangePinScreen(state, {}, {}, {}, {})
        }

    @Test
    fun changePinNew() =
        check {
            ChangePinScreen(ChangePinUiState(ChangePinUiState.Step.NewPin, digitCount = 8), {}, {}, {}, {})
        }

    @Test
    fun backup() {
        val vm = BackupViewModel({ false }, { _, _ -> ExportResult.Saved }, { LocalDate.of(2026, 12, 23) })
        check { BackupScreen(vm, {}, {}, {}) }
    }

    @Test
    fun importPasswordThenSummary() {
        val version = BackupVersion("v", 1, 1, EntryFields("Contoh", null, null), "palsu".toByteArray(), null)
        val payload = BackupPayload(CREATED_AT, "0.4.0", SortMode.AZ, listOf(BackupEntry("e", 1, 0, listOf(version))))
        val file = DocumentInfo("stored-backup-2026-12-01.stored", 48_000)
        val steps =
            ImportSteps(
                readHeader = { HeaderCheck.Ok(file) },
                fileInfo = { file },
                open = { _, _ -> OpenResult.Opened(OpenedBackup(payload)) },
                apply = { ImportResult.Imported },
                currentEntries = { 128 },
            )
        val vm = ImportViewModel(steps)
        show { ImportScreen(vm, {}, {}, openPicker = { vm.onPicked("content://docs/palsu") }) }
        awaitTag(IMPORT_OPEN_TAG)
        assertUsable()

        compose.onNodeWithContentDescription("Password backup").performTextReplacement("palsu-palsu")
        compose.onNodeWithTag(IMPORT_OPEN_TAG).performSemanticsAction(SemanticsActions.OnClick)
        awaitTag(IMPORT_REPLACE_TAG)
        assertUsable()
    }

    private fun awaitTag(tag: String) =
        compose.waitUntil(TIMEOUT_MILLIS) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }

    private companion object {
        const val FONT_SCALE = 2f
        const val MIN_TOUCH_DP = 48
        const val TIMEOUT_MILLIS = 5_000L
        const val CREATED_AT = 1_764_599_400_000L
    }
}
