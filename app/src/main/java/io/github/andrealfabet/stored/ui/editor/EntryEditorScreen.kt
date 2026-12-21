package io.github.andrealfabet.stored.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.NoteTone
import io.github.andrealfabet.stored.ui.designsystem.StoredFormTextField
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredSecureTextField
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.WarningNote

/** Test tag of the "Simpan" button in the top bar. */
const val EDITOR_SAVE_TAG = "editor_save"

/**
 * ui-09: "Tambah entri" and "Edit entri" (REQ-13.1 to REQ-13.3, REQ-13.6 to REQ-13.11). A new entry has no
 * version row, no copy buttons and no "Hapus entri".
 * [onClose] leaves the form after a save or on Kembali.
 */
@Composable
fun EntryEditorScreen(
    vm: EntryEditorViewModel,
    onClose: () -> Unit,
) {
    LaunchedEffect(vm.closed) { if (vm.closed) onClose() }
    val c = StoredTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .imePadding(),
    ) {
        EditorTopBar(
            title = stringResource(if (vm.isNew) R.string.editor_title_new else R.string.editor_title_edit),
            canSave = vm.canSave,
            onBack = onClose,
            onSave = vm::onSave,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = StoredSpacing.m, end = StoredSpacing.m, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            EditorFields(vm)
            if (vm.loadFailed) WarningNote(stringResource(R.string.editor_load_failed), tone = NoteTone.Danger)
            if (vm.failed) WarningNote(stringResource(R.string.editor_save_failed), tone = NoteTone.Danger)
            vm.current?.let { VersionRow(it.versionNo, it.changedAt) }
        }
    }
}

@Composable
private fun EditorFields(vm: EntryEditorViewModel) {
    val editing = !vm.isNew
    StoredFormTextField(vm.title, stringResource(R.string.field_title), Modifier.fillMaxWidth())
    StoredFormTextField(
        vm.url,
        stringResource(R.string.field_url),
        Modifier.fillMaxWidth(),
        keyboardType = KeyboardType.Uri,
        trailing = if (editing) ({ CopyButton(R.string.editor_copy_url, vm.url, vm::onCopyUrl) }) else null,
    )
    StoredFormTextField(
        vm.username,
        stringResource(R.string.field_username),
        Modifier.fillMaxWidth(),
        trailing =
            if (editing) ({ CopyButton(R.string.editor_copy_username, vm.username, vm::onCopyUsername) }) else null,
    )
    StoredSecureTextField(
        vm.password,
        stringResource(R.string.field_password),
        Modifier.fillMaxWidth(),
        supportingText = if (editing) stringResource(R.string.editor_history_note) else null,
    )
}

/** 48 dp copy button, off while its field is empty. */
@Composable
private fun CopyButton(
    @StringRes label: Int,
    field: TextFieldState,
    onCopy: () -> Unit,
) {
    StoredIconButton(StoredIcons.Copy, stringResource(label), onCopy, enabled = field.text.isNotBlank())
}

/**
 * "Versi N · diubah <tanggal, jam>" of the current version (REQ-13.11). Plain text for now: the history screen
 * it will open comes in spec 3 (entry-history).
 */
@Composable
private fun VersionRow(
    versionNo: Int,
    changedAt: Long,
) {
    val c = StoredTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(StoredTheme.shapes.medium)
            .background(c.surface)
            .border(1.dp, c.line, StoredTheme.shapes.medium)
            .padding(horizontal = StoredSpacing.m, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StoredSpacing.s),
    ) {
        Icon(StoredIcons.Clock, contentDescription = null, tint = c.ink2, modifier = Modifier.size(22.dp))
        Text(
            stringResource(R.string.editor_version_line, versionNo, formatChangedAt(changedAt)),
            style = StoredTheme.typography.body,
            color = c.ink2,
        )
    }
}

/** 64 dp bar: Kembali, the screen title, and a 40 dp amber "Simpan" inside a 48 dp touch target. */
@Composable
private fun EditorTopBar(
    title: String,
    canSave: Boolean,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val c = StoredTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StoredIconButton(StoredIcons.Back, stringResource(R.string.action_back), onBack, tint = c.ink)
        Text(
            title,
            style = StoredTheme.typography.title,
            color = c.ink,
            maxLines = 1,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Box(
            Modifier
                .heightIn(min = StoredSpacing.minTouch)
                .padding(end = 8.dp)
                .testTag(EDITOR_SAVE_TAG)
                .clickable(enabled = canSave, role = Role.Button, onClick = onSave),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .height(40.dp)
                    .clip(StoredTheme.shapes.small)
                    .background(if (canSave) c.amber else c.field)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.action_save),
                    style = StoredTheme.typography.button,
                    color = if (canSave) c.ink else c.disabledInk,
                )
            }
        }
    }
}
