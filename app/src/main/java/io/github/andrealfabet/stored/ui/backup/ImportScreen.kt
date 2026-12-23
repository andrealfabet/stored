package io.github.andrealfabet.stored.ui.backup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.backup.DocumentInfo
import io.github.andrealfabet.stored.ui.designsystem.ButtonVariant
import io.github.andrealfabet.stored.ui.designsystem.NoteTone
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredSecureTextField
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.WarningNote

/** Test tag of "Buka file". */
const val IMPORT_OPEN_TAG = "import_open"

/** Test tag of "Ganti vault dengan backup". */
const val IMPORT_REPLACE_TAG = "import_replace"

/**
 * `ui-13` and `ui-14` "Import backup" (REQ-28, REQ-29). The system "open" picker opens as soon as the screen does;
 * [openPicker] launches it and the route calls [ImportViewModel.onPicked] with its answer. [beforePicker] runs right
 * before, so the vault stays open behind the picker (REQ-31.2). [onBack] goes back to Settings; [onImported] goes to
 * the list, which says "Vault dipulihkan dari backup" (REQ-29.6).
 */
@Composable
fun ImportScreen(
    vm: ImportViewModel,
    onBack: () -> Unit,
    onImported: () -> Unit,
    openPicker: () -> Unit,
    beforePicker: () -> Unit = {},
) {
    LaunchedEffect(vm.pickerRequested) {
        if (!vm.pickerRequested) return@LaunchedEffect
        vm.onPickerShown()
        beforePicker()
        openPicker()
    }
    // The key's own value, not vm.phase read again: a phase set while the effect starts must not leave twice.
    val current = vm.phase
    LaunchedEffect(current) {
        when (current) {
            ImportPhase.Imported -> onImported()
            ImportPhase.Left -> onBack()
            else -> Unit
        }
    }
    val leave = { if (vm.onLeave()) onBack() }
    // While a step runs, Kembali does nothing (REQ-31.4).
    BackHandler(onBack = leave)
    val c = StoredTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .imePadding(),
    ) {
        BackupTopBar(stringResource(R.string.settings_import), enabled = !vm.busy, onBack = leave)
        when (val phase = vm.phase) {
            is ImportPhase.Rejected -> Rejected(phase, onChange = vm::onChangeFile)
            is ImportPhase.Password -> PasswordStep(vm, phase.file, phase)
            is ImportPhase.Opening -> PasswordStep(vm, phase.file, null)
            is ImportPhase.Summary -> SummaryStep(phase, applying = false, vm::onReplace, leave)
            ImportPhase.Applying, ImportPhase.Imported -> SummaryStep(vm.lastSummary, applying = true, {}, {})
            else -> Unit
        }
    }
}

@Composable
private fun ColumnScope.Body(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(start = StoredSpacing.m, end = StoredSpacing.m, top = 4.dp, bottom = StoredSpacing.l),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        content = content,
    )
}

/** REQ-28.2: the message, and no password field. "Ganti" picks another file. */
@Composable
private fun ColumnScope.Rejected(
    phase: ImportPhase.Rejected,
    onChange: () -> Unit,
) {
    Body {
        phase.file?.let { FileCard(it, enabled = true, onChange = onChange) }
        WarningNote(stringResource(phase.message), Modifier.fillMaxWidth(), tone = NoteTone.Danger)
    }
}

/** `ui-13`. [phase] is null while "Membuka file…" runs. */
@Composable
private fun ColumnScope.PasswordStep(
    vm: ImportViewModel,
    file: DocumentInfo,
    phase: ImportPhase.Password?,
) {
    val opening = phase == null
    Body {
        FileCard(file, enabled = !opening, onChange = vm::onChangeFile)
        StoredSecureTextField(
            vm.password,
            stringResource(R.string.backup_password),
            Modifier.fillMaxWidth(),
            error = if (phase?.wrongPassword == true) stringResource(R.string.import_wrong_password) else null,
        )
        Text(stringResource(R.string.import_note), style = StoredTheme.typography.body, color = StoredTheme.colors.ink3)
        phase?.failure?.let { WarningNote(stringResource(it), Modifier.fillMaxWidth(), tone = NoteTone.Danger) }
    }
    StoredButton(
        text = stringResource(if (opening) R.string.import_opening else R.string.import_open),
        onClick = vm::onOpen,
        enabled = vm.canOpen,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = StoredSpacing.m, end = StoredSpacing.m, bottom = StoredSpacing.l)
                .testTag(IMPORT_OPEN_TAG),
    )
}

/** `ui-14`. While [applying], both buttons are off (REQ-31.4). */
@Composable
private fun ColumnScope.SummaryStep(
    summary: ImportPhase.Summary?,
    applying: Boolean,
    onReplace: () -> Unit,
    onCancel: () -> Unit,
) {
    Body { summary?.let { SummaryContent(it) } }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = StoredSpacing.m, end = StoredSpacing.m, bottom = StoredSpacing.l),
        verticalArrangement = Arrangement.spacedBy(StoredSpacing.xs),
    ) {
        // Replacing the vault cannot be undone from here: no touch through another app's overlay (REQ-29.7).
        StoredButton(
            text = stringResource(R.string.import_replace),
            onClick = onReplace,
            variant = ButtonVariant.Dark,
            enabled = !applying,
            filterObscuredTouches = true,
            modifier = Modifier.fillMaxWidth().testTag(IMPORT_REPLACE_TAG),
        )
        StoredButton(
            text = stringResource(R.string.action_cancel),
            onClick = onCancel,
            variant = ButtonVariant.Text,
            enabled = !applying,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
