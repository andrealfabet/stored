package io.github.andrealfabet.stored.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.AutoLockTimeout
import io.github.andrealfabet.stored.ui.designsystem.ButtonVariant
import io.github.andrealfabet.stored.ui.designsystem.FilterTouchesWhenObscured
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredSwitch
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureAlertDialog
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureBottomSheet

/**
 * ui-11, Security section only (task 13.1): fingerprint, Ganti PIN, Kunci otomatis, Hapus vault setelah 10 kali
 * gagal. The clipboard row and the Data section come with specs 2 and 4.
 */
@Composable
fun SecuritySettingsScreen(
    state: SecuritySettingsUiState,
    actions: SecuritySettingsActions,
    onBack: () -> Unit,
    onChangePin: () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState()),
    ) {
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
                stringResource(R.string.settings),
                style = t.title,
                color = c.ink,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(
            stringResource(R.string.settings_section_security).uppercase(),
            style = t.label,
            color = c.ink3,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp).semantics { heading() },
        )
        SecurityCard(state, actions, onChangePin)
    }
    if (state.autoLockSheetOpen) AutoLockSheet(state.autoLockTimeout, actions)
    if (state.wipeConfirmationPending) WipeAfterTenDialog(actions)
}

/**
 * Confirmation before the wipe option goes on (REQ-9.5): a secure dialog (REQ-7.2) whose window drops touches
 * that arrive through another app's overlay, so a tapjacking overlay cannot press "Aktifkan" (REQ-7.3).
 */
@Composable
private fun WipeAfterTenDialog(actions: SecuritySettingsActions) {
    SecureAlertDialog(
        onDismissRequest = actions::onWipeAfterTenCancel,
        icon = { Icon(StoredIcons.Warning, contentDescription = null, tint = StoredTheme.colors.danger) },
        title = { Text(stringResource(R.string.wipe_after_ten_confirm_title), style = StoredTheme.typography.heading) },
        text = { Text(stringResource(R.string.wipe_after_ten_confirm_body), style = StoredTheme.typography.body) },
        confirmButton = {
            FilterTouchesWhenObscured()
            StoredButton(
                text = stringResource(R.string.wipe_after_ten_confirm_action),
                onClick = actions::onWipeAfterTenConfirm,
                variant = ButtonVariant.Danger,
                modifier = Modifier.testTag("wipe_confirm"),
            )
        },
        dismissButton = {
            StoredButton(
                text = stringResource(R.string.action_cancel),
                onClick = actions::onWipeAfterTenCancel,
                variant = ButtonVariant.Text,
            )
        },
    )
}

@Composable
private fun SecurityCard(
    state: SecuritySettingsUiState,
    actions: SecuritySettingsActions,
    onChangePin: () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(c.surface),
    ) {
        BiometricRow(state, actions)
        RowDivider()
        SettingsRow(
            icon = StoredIcons.Lock,
            title = stringResource(R.string.settings_change_pin),
            onClick = onChangePin,
            tag = "settings_change_pin",
        ) { Chevron() }
        RowDivider()
        SettingsRow(
            icon = StoredIcons.Clock,
            title = stringResource(R.string.settings_auto_lock),
            subtitle = stringResource(R.string.settings_auto_lock_hint),
            onClick = actions::onAutoLockClick,
            tag = "settings_auto_lock",
        ) {
            Text(stringResource(state.autoLockTimeout.label()), style = t.secondary, color = c.ink2)
            Chevron()
        }
        RowDivider()
        SettingsRow(
            icon = StoredIcons.Warning,
            title = stringResource(R.string.settings_wipe_after_ten),
            subtitle =
                stringResource(
                    if (state.wipeAfterTenEnabled) {
                        R.string.settings_wipe_after_ten_on
                    } else {
                        R.string.settings_wipe_after_ten_off
                    },
                ),
        ) {
            StoredSwitch(
                checked = state.wipeAfterTenEnabled,
                onCheckedChange = actions::onWipeAfterTenChange,
                contentDescription = stringResource(R.string.settings_wipe_after_ten),
                enabled = state.loaded,
                modifier = Modifier.testTag("settings_wipe_switch"),
            )
        }
    }
}

@Composable
private fun BiometricRow(
    state: SecuritySettingsUiState,
    actions: SecuritySettingsActions,
) {
    val title = stringResource(R.string.settings_biometric)
    SettingsRow(
        icon = StoredIcons.Fingerprint,
        title = title,
        subtitle = stringResource(R.string.settings_biometric_unavailable).takeIf { !state.biometricAvailable },
    ) {
        StoredSwitch(
            checked = state.biometricEnabled,
            onCheckedChange = actions::onBiometricChange,
            contentDescription = title,
            enabled = state.loaded && state.biometricSwitchEnabled,
            modifier = Modifier.testTag("settings_biometric_switch"),
        )
    }
}

/** "Kunci otomatis" choices (REQ-9.4), in a secure sheet (REQ-7.2). */
@OptIn(ExperimentalMaterial3Api::class) // SecureBottomSheet's default sheet state.
@Composable
private fun AutoLockSheet(
    current: AutoLockTimeout,
    actions: SecuritySettingsActions,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    SecureBottomSheet(onDismissRequest = actions::onAutoLockDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.settings_auto_lock),
                style = t.heading,
                color = c.ink,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp).semantics { heading() },
            )
            for (option in AutoLockTimeout.entries) {
                val selected = option == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .selectable(selected = selected, role = Role.RadioButton) { actions.onAutoLockChosen(option) }
                        .padding(horizontal = 24.dp)
                        .testTag("auto_lock_${option.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(option.label()),
                        style = t.body,
                        color = c.ink,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            StoredIcons.Check,
                            contentDescription = null,
                            tint = c.ink,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    tag: String? = null,
    trailing: @Composable () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.ink2, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = t.body, fontWeight = FontWeight.Medium, color = c.ink)
            if (subtitle != null) Text(subtitle, style = t.caption, color = c.ink3)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { trailing() }
    }
}

@Composable
private fun Chevron() {
    Icon(
        StoredIcons.ChevronRight,
        contentDescription = null,
        tint = StoredTheme.colors.ink3,
        modifier = Modifier.size(18.dp),
    )
}

@Composable
private fun RowDivider() {
    Spacer(
        Modifier
            .padding(start = 52.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(StoredTheme.colors.line),
    )
}

private fun AutoLockTimeout.label(): Int =
    when (this) {
        AutoLockTimeout.IMMEDIATE -> R.string.auto_lock_immediate
        AutoLockTimeout.SECONDS_30 -> R.string.auto_lock_30s
        AutoLockTimeout.MINUTE_1 -> R.string.auto_lock_1m
        AutoLockTimeout.MINUTES_5 -> R.string.auto_lock_5m
    }
