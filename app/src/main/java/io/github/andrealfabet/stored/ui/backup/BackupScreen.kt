package io.github.andrealfabet.stored.ui.backup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.NoteTone
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredSecureTextField
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.WarningNote

/** Test tag of "Pilih lokasi dan simpan". */
const val BACKUP_SAVE_TAG = "backup_save"

/**
 * `ui-12` "Backup vault" (REQ-26.2 to REQ-26.8). [openPicker] opens the system "save as" picker with the offered
 * name; the route calls [BackupViewModel.onPicked] with its answer. [beforePicker] runs right before it, so the
 * vault stays open behind the picker (REQ-31.2). [onSaved] leaves for Settings, which says "Backup tersimpan".
 */
@Composable
fun BackupScreen(
    vm: BackupViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    openPicker: (suggestedName: String) -> Unit,
    beforePicker: () -> Unit = {},
) {
    PickerLauncher(vm, beforePicker, openPicker)
    val current = vm.phase
    LaunchedEffect(current) { if (current == BackupPhase.Saved) onSaved() }
    // While the backup is written, Kembali does nothing (REQ-31.4).
    BackHandler(onBack = { if (!vm.busy) onBack() })
    val c = StoredTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .imePadding(),
    ) {
        BackupTopBar(stringResource(R.string.backup_title), enabled = !vm.busy, onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = StoredSpacing.m, end = StoredSpacing.m, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Intro()
            StoredSecureTextField(
                vm.password,
                stringResource(R.string.backup_password),
                Modifier.fillMaxWidth(),
                supportingText = stringResource(R.string.backup_password_hint),
                error = if (vm.sameAsPin) stringResource(R.string.backup_same_as_pin) else null,
            )
            StoredSecureTextField(
                vm.repeat,
                stringResource(R.string.backup_password_repeat),
                Modifier.fillMaxWidth(),
                trailing = if (vm.matches) ({ MatchMark() }) else null,
            )
            WarningNote(stringResource(R.string.backup_warning))
            ConfirmBox(vm.confirmed, enabled = !vm.busy, onChange = vm::onConfirmedChange)
            vm.failure?.let { WarningNote(stringResource(it), tone = NoteTone.Danger) }
        }
        StoredButton(
            text =
                stringResource(
                    if (vm.phase == BackupPhase.Working) R.string.backup_working else R.string.backup_save,
                ),
            onClick = vm::onSave,
            enabled = vm.canSave,
            icon = StoredIcons.Upload,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = StoredSpacing.m, end = StoredSpacing.m, bottom = 24.dp)
                    .testTag(BACKUP_SAVE_TAG),
        )
    }
}

/** Opens the picker once the ViewModel asks for it, with the vault kept open behind it (REQ-31.2). */
@Composable
private fun PickerLauncher(
    vm: BackupViewModel,
    beforePicker: () -> Unit,
    openPicker: (suggestedName: String) -> Unit,
) {
    LaunchedEffect(vm.pickerName) {
        val name = vm.pickerName ?: return@LaunchedEffect
        vm.onPickerShown()
        beforePicker()
        openPicker(name)
    }
}

/** Top bar of the backup and import screens: Kembali and the title. */
@Composable
internal fun BackupTopBar(
    title: String,
    enabled: Boolean,
    onBack: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StoredIconButton(
            StoredIcons.Back,
            stringResource(R.string.action_back),
            onBack,
            enabled = enabled,
            tint = StoredTheme.colors.ink,
        )
        Text(
            title,
            style = StoredTheme.typography.title,
            color = StoredTheme.colors.ink,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** "Semua entri … ke satu file **.stored** yang terenkripsi." */
@Composable
private fun Intro() {
    val c = StoredTheme.colors
    val text =
        buildAnnotatedString {
            append(stringResource(R.string.backup_intro_start))
            withStyle(SpanStyle(color = c.ink, fontWeight = FontWeight.SemiBold)) { append(".stored") }
            append(stringResource(R.string.backup_intro_end))
        }
    Text(text, style = StoredTheme.typography.body, color = c.ink2)
}

/** "Cocok" with a check, in text so it does not rely on colour alone. */
@Composable
private fun MatchMark() {
    val c = StoredTheme.colors
    Row(
        Modifier.padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(StoredIcons.Check, contentDescription = null, tint = c.success, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.backup_match), style = StoredTheme.typography.fieldLabel, color = c.success)
    }
}

/** The whole row is one 48 dp checkbox, read by TalkBack with its text (REQ-31.7). */
@Composable
private fun ConfirmBox(
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val c = StoredTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = StoredSpacing.minTouch)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(shape)
                .background(if (checked) c.ink else Color.Transparent)
                .border(2.dp, c.ink, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(StoredIcons.Check, contentDescription = null, tint = c.surface, modifier = Modifier.size(16.dp))
            }
        }
        Text(stringResource(R.string.backup_confirm), style = StoredTheme.typography.body, color = c.ink)
        Spacer(Modifier.weight(1f, fill = false))
    }
}
