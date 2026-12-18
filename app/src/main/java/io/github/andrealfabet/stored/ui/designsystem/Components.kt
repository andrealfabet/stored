package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Button styles on the Fondasi sheet. */
enum class ButtonVariant {
    /** Amber: the main action of a screen. */
    Primary,

    /** Ink: a large action that cannot be undone. */
    Dark,
    Danger,
    Secondary,
    Text,
}

/**
 * 56 dp button (REQ-10.4). Disabled buttons of every variant use the `field` background, as on the sheet.
 * [filterObscuredTouches] is for confirmations of dangerous actions (REQ-7.3).
 */
@Composable
fun StoredButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    filterObscuredTouches: Boolean = false,
) {
    if (filterObscuredTouches) FilterTouchesWhenObscured()
    val c = StoredTheme.colors
    val shape = StoredTheme.shapes.medium
    val (background, content) =
        when {
            !enabled && variant == ButtonVariant.Text -> Color.Transparent to c.disabledInk
            !enabled -> c.field to c.disabledInk
            variant == ButtonVariant.Primary -> c.amber to c.ink
            variant == ButtonVariant.Dark -> c.ink to c.surface
            variant == ButtonVariant.Danger -> c.danger to c.surface
            else -> Color.Transparent to c.ink
        }
    val border =
        if (variant == ButtonVariant.Secondary && enabled) {
            Modifier.border(1.5.dp, c.outline, shape)
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .heightIn(min = StoredSpacing.buttonHeight)
                .clip(shape)
                .background(background)
                .then(border)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = StoredSpacing.l),
        horizontalArrangement = Arrangement.spacedBy(StoredSpacing.xs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(text, style = StoredTheme.typography.button, color = content)
    }
}

/** 48 dp icon-only button; [contentDescription] is required for TalkBack (REQ-10.3). */
@Composable
fun StoredIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = StoredTheme.colors.ink2,
) {
    Box(
        modifier =
            modifier
                .size(StoredSpacing.minTouch)
                .clip(CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else StoredTheme.colors.disabledInk)
    }
}

/**
 * 56 dp text field with a label above and an optional error line below. [password] hides the text and
 * turns off suggestions. [trailing] holds 48 dp icon buttons such as Salin or Tampilkan.
 */
@Composable
fun StoredTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    errorText: String? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = StoredTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val (borderWidth, borderColor) =
        when {
            errorText != null -> 2.dp to c.danger
            focused -> 2.dp to c.ink
            else -> 1.dp to c.line
        }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = StoredTheme.typography.fieldLabel, color = c.ink2)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = StoredTheme.typography.input.copy(color = c.ink),
            cursorBrush = SolidColor(c.ink),
            interactionSource = interaction,
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions =
                if (password) {
                    KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                } else {
                    KeyboardOptions.Default
                },
            modifier =
                Modifier.semantics {
                    this.contentDescription = label
                    if (errorText != null) error(errorText)
                },
            decorationBox = { inner ->
                Row(
                    modifier =
                        Modifier
                            .heightIn(min = StoredSpacing.buttonHeight)
                            .clip(StoredTheme.shapes.field)
                            .background(c.surface)
                            .border(borderWidth, borderColor, StoredTheme.shapes.field)
                            .padding(start = StoredSpacing.m, end = StoredSpacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { inner() }
                    trailing?.invoke()
                }
            },
        )
        if (errorText != null) Text(errorText, style = StoredTheme.typography.caption, color = c.danger)
    }
}

/**
 * 52 x 32 dp switch inside a 48 dp touch target. On: ink track, amber thumb. Off: outline track, white thumb.
 */
@Composable
fun StoredSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = StoredTheme.colors
    Box(
        modifier =
            modifier
                .heightIn(min = StoredSpacing.minTouch)
                .width(52.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 52.dp, height = 32.dp)
                .clip(CircleShape)
                .background(if (checked) c.ink else c.outline),
        ) {
            Box(
                Modifier
                    .offset(x = if (checked) 24.dp else 4.dp, y = 4.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (checked) c.amber else c.surface),
            )
        }
    }
}

/** Ink snackbar with an optional amber action ("Urungkan"). Announced politely by TalkBack. */
@Composable
fun StoredSnackbar(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val c = StoredTheme.colors
    Row(
        modifier =
            modifier
                .heightIn(min = StoredSpacing.buttonHeight)
                .clip(StoredTheme.shapes.medium)
                .background(c.ink)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(start = 18.dp, end = StoredSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, style = StoredTheme.typography.body, color = c.surface, modifier = Modifier.weight(1f))
        if (actionLabel != null) {
            Box(
                Modifier
                    .heightIn(min = StoredSpacing.minTouch)
                    .clip(StoredTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(actionLabel, style = StoredTheme.typography.snackbarAction, color = c.amber)
            }
        }
    }
}

enum class NoteTone {
    Warning,
    Danger,

    /** Neutral information, e.g. the fingerprint note in ui-02. */
    Info,
}

/** Tinted note with a warning icon, e.g. "Password backup tidak bisa dipulihkan." */
@Composable
fun WarningNote(
    text: String,
    modifier: Modifier = Modifier,
    tone: NoteTone = NoteTone.Warning,
    icon: ImageVector = StoredIcons.Warning,
) {
    val c = StoredTheme.colors
    val (background, iconTint) =
        when (tone) {
            NoteTone.Warning -> c.amberTint to c.amberInk
            NoteTone.Danger -> c.dangerTint to c.danger
            NoteTone.Info -> c.field to c.ink2
        }
    Row(
        modifier =
            modifier
                .clip(StoredTheme.shapes.medium)
                .background(background)
                .padding(horizontal = StoredSpacing.m, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(StoredSpacing.s),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.padding(top = 1.dp).size(20.dp),
        )
        Text(text, style = StoredTheme.typography.note, color = c.ink)
    }
}
