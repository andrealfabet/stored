package io.github.andrealfabet.stored.ui.editor

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.ButtonVariant
import io.github.andrealfabet.stored.ui.designsystem.NoteTone
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredFormTextField
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredSecureTextField
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.WarningNote
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureAlertDialog

/** Test tag of the "Simpan" button in the top bar. */
const val EDITOR_SAVE_TAG = "editor_save"

/** Test tag of the confirm button in the form's dialogs. */
const val EDITOR_CONFIRM_TAG = "editor_confirm"

/**
 * ui-09: "Tambah entri" and "Edit entri" (REQ-13.1 to REQ-13.3, REQ-13.6 to REQ-13.11). A new entry has no
 * version row, no copy buttons and no "Hapus entri".
 * [onExit] leaves the form once [EntryEditorViewModel.exit] is set: after a save, Kembali, or a delete.
 * [onOpenHistory] opens "Riwayat versi" of the entry (REQ-22.1).
 */
@Composable
fun EntryEditorScreen(
    vm: EntryEditorViewModel,
    onExit: (EditorExit) -> Unit,
    onOpenHistory: (entryId: String) -> Unit = {},
) {
    LaunchedEffect(vm.exit) { vm.exit?.let(onExit) }
    LaunchedEffect(vm.history.entryId) {
        val id = vm.history.entryId ?: return@LaunchedEffect
        vm.history.opened()
        onOpenHistory(id)
    }
    BackHandler(onBack = vm::onBack)
    EditorDialogs(vm)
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
            onBack = vm::onBack,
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
            vm.current?.let { VersionRow(it.versionNo, it.changedAt, vm::onVersionClick) }
            if (vm.deleteFailed) WarningNote(stringResource(R.string.editor_delete_failed), tone = NoteTone.Danger)
            if (vm.current != null) {
                StoredButton(
                    text = stringResource(R.string.editor_delete),
                    onClick = vm::onDeleteClick,
                    variant = ButtonVariant.DangerText,
                    icon = StoredIcons.Trash,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * "Buang perubahan?" and the delete confirmation, both secure windows (REQ-7.2). The delete button drops touches
 * that come through another app's overlay (REQ-7.3).
 */
@Composable
private fun EditorDialogs(vm: EntryEditorViewModel) {
    when (vm.dialog) {
        EditorDialog.DiscardChanges, EditorDialog.DiscardBeforeHistory -> {
            ConfirmDialog(
                title = stringResource(R.string.editor_discard_title),
                body = stringResource(R.string.editor_discard_body),
                action = stringResource(R.string.editor_discard_action),
                onConfirm = vm::onDiscardConfirm,
                onDismiss = vm::onDialogDismiss,
            )
        }

        EditorDialog.ConfirmDelete -> {
            ConfirmDialog(
                title =
                    stringResource(
                        R.string.editor_delete_title,
                        vm.current
                            ?.fields
                            ?.title
                            .orEmpty(),
                    ),
                body = stringResource(R.string.editor_delete_body),
                action = stringResource(R.string.editor_delete_action),
                onConfirm = vm::onDeleteConfirm,
                onDismiss = vm::onDialogDismiss,
                filterObscuredTouches = true,
            )
        }

        null -> {
            Unit
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    action: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    filterObscuredTouches: Boolean = false,
) {
    SecureAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = StoredTheme.typography.heading) },
        text = { Text(body, style = StoredTheme.typography.body) },
        confirmButton = {
            StoredButton(
                text = action,
                onClick = onConfirm,
                variant = ButtonVariant.Danger,
                filterObscuredTouches = filterObscuredTouches,
                modifier = Modifier.testTag(EDITOR_CONFIRM_TAG),
            )
        },
        dismissButton = {
            StoredButton(stringResource(R.string.action_cancel), onDismiss, variant = ButtonVariant.Text)
        },
    )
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
        trailing = if (editing) ({ CopyButton(R.string.editor_copy_url, vm.url, vm.copy::invoke) }) else null,
    )
    StoredFormTextField(
        vm.username,
        stringResource(R.string.field_username),
        Modifier.fillMaxWidth(),
        trailing = if (editing) ({ CopyButton(R.string.editor_copy_username, vm.username, vm.copy::invoke) }) else null,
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
    onCopy: (TextFieldState) -> Unit,
) {
    StoredIconButton(StoredIcons.Copy, stringResource(label), { onCopy(field) }, enabled = field.text.isNotBlank())
}

/**
 * "Versi N · diubah <tanggal, jam>" of the current version (REQ-13.11), a button with a chevron that opens
 * "Riwayat versi" (REQ-22.1). TalkBack reads "Riwayat versi" before the row's text.
 */
@Composable
private fun VersionRow(
    versionNo: Int,
    changedAt: Long,
    onClick: () -> Unit,
) {
    val c = StoredTheme.colors
    val label = stringResource(R.string.history_title)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = StoredSpacing.minTouch)
            .clip(StoredTheme.shapes.medium)
            .background(c.surface)
            .border(1.dp, c.line, StoredTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = StoredSpacing.m, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StoredSpacing.s),
    ) {
        Icon(StoredIcons.Clock, contentDescription = null, tint = c.ink2, modifier = Modifier.size(22.dp))
        Text(
            stringResource(R.string.editor_version_line, versionNo, formatChangedAt(changedAt)),
            style = StoredTheme.typography.body,
            color = c.ink2,
            modifier = Modifier.weight(1f),
        )
        Icon(StoredIcons.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(20.dp))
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
