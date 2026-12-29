package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R

/**
 * Form text field over [TextFieldState] (entry form, REQ-13). The keyboard is asked not to learn what is typed
 * ([NoPersonalizedLearning], ADR-16). [trailing] holds 48 dp icon buttons such as "Salin username".
 */
@Composable
fun StoredFormTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        NoPersonalizedLearning {
            BasicTextField(
                state = state,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = StoredTheme.typography.input.copy(color = StoredTheme.colors.ink),
                cursorBrush = SolidColor(StoredTheme.colors.ink),
                interactionSource = interaction,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.semantics { contentDescription = label },
                decorator = { inner -> FieldFrame(focused, error = false, trailing = trailing, inner = inner) },
            )
        }
    }
}

/**
 * Password field (REQ-13.4, REQ-13.5): hidden by default, shown only while the eye button is on. Uses
 * `KeyboardType.Password`, autocorrect off, and [NoPersonalizedLearning]. [trailing] comes after the eye button;
 * [supportingText] is a grey line under the field, replaced by [error] in red, with a red frame, when set.
 *
 * While hidden, accessibility gets one bullet per character instead of the text, as a platform password EditText
 * does; `BasicSecureTextField` alone hands the real text to every accessibility service (STR-26). With the eye on,
 * the text is given as shown, so TalkBack users can still hear it on request (REQ-15.9).
 */
@Composable
fun StoredSecureTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    error: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var visible by remember { mutableStateOf(false) }
    // Read in composition, so the bullets follow every edit.
    val masked = if (visible) null else AnnotatedString(BULLET.repeat(state.text.length))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        NoPersonalizedLearning {
            BasicSecureTextField(
                state = state,
                textStyle = StoredTheme.typography.input.copy(color = StoredTheme.colors.ink),
                cursorBrush = SolidColor(StoredTheme.colors.ink),
                interactionSource = interaction,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                modifier =
                    Modifier.semantics {
                        contentDescription = label
                        if (error != null) error(error)
                        if (masked != null) editableText = masked
                    },
                decorator = { inner ->
                    FieldFrame(focused, error = error != null, inner = inner) {
                        EyeButton(visible) { visible = !visible }
                        trailing?.invoke()
                    }
                },
            )
        }
        when {
            error != null -> {
                Text(
                    error,
                    style = StoredTheme.typography.caption,
                    color = StoredTheme.colors.danger,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            supportingText != null -> {
                Text(supportingText, style = StoredTheme.typography.caption, color = StoredTheme.colors.ink3)
            }
        }
    }
}

/** The visible label. The field says it itself, so TalkBack would otherwise stop here first and read it twice. */
@Composable
private fun FieldLabel(label: String) {
    Text(
        label,
        style = StoredTheme.typography.fieldLabel,
        color = StoredTheme.colors.ink2,
        modifier = Modifier.semantics { hideFromAccessibility() },
    )
}

@Composable
private fun EyeButton(
    visible: Boolean,
    onToggle: () -> Unit,
) {
    val description =
        stringResource(if (visible) R.string.field_hide_password else R.string.field_show_password)
    StoredIconButton(
        icon = if (visible) StoredIcons.EyeOff else StoredIcons.Eye,
        contentDescription = description,
        onClick = onToggle,
    )
}

/** 56 dp field box shared by every text field: 1 dp line, 2 dp ink when focused, 2 dp danger on error. */
@Composable
internal fun FieldFrame(
    focused: Boolean,
    error: Boolean,
    inner: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = StoredTheme.colors
    val (borderWidth, borderColor) =
        when {
            error -> 2.dp to c.danger
            focused -> 2.dp to c.ink
            else -> 1.dp to c.line
        }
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
}

/** What accessibility reads for each hidden password character. */
private const val BULLET = "\u2022"
