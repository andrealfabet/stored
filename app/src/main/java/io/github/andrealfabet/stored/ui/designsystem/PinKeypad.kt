package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R

private val KeySize = 76.dp
private val KeyGapH = 28.dp
private val KeyGapV = 16.dp
private val DotSize = 14.dp
private val DotGap = 16.dp

/**
 * The in-app PIN keypad of ui-01, ui-03 and ui-04 (REQ-1.2): 76 dp keys, fingerprint key bottom left,
 * delete bottom right. Digits go out one by one through [onDigit]; the keypad keeps nothing.
 *
 * While it is on screen the window drops touches that arrive through another app's overlay (REQ-7.3).
 * [digitsEnabled] false is the cooldown state (REQ-3.7): digits and delete are off, the fingerprint key
 * stays as [onBiometric] says. [onBiometric] null leaves its slot empty.
 */
@Composable
fun PinKeypad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    digitsEnabled: Boolean = true,
    onBiometric: (() -> Unit)? = null,
) {
    FilterTouchesWhenObscured()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(KeyGapV)) {
        for (row in listOf("123", "456", "789")) {
            KeyRow {
                for (d in row) DigitKey(d, digitsEnabled, onDigit)
            }
        }
        KeyRow {
            if (onBiometric != null) {
                val label = stringResource(R.string.pin_key_biometric)
                IconKey(StoredIcons.Fingerprint, label, true, onBiometric, tag = "pin_key_biometric")
            } else {
                Box(Modifier.size(KeySize))
            }
            DigitKey('0', digitsEnabled, onDigit)
            val label = stringResource(R.string.pin_key_delete)
            IconKey(StoredIcons.Backspace, label, enabled = digitsEnabled, onClick = onDelete, tag = "pin_key_delete")
        }
    }
}

@Composable
private fun KeyRow(content: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(KeyGapH),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun DigitKey(
    digit: Char,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
) {
    val c = StoredTheme.colors
    Box(
        modifier =
            Modifier
                .size(KeySize)
                .clip(CircleShape)
                .background(if (enabled) c.surface else c.field)
                .clickable(enabled = enabled, role = Role.Button) { onDigit(digit) }
                .testTag("pin_key_$digit"),
        contentAlignment = Alignment.Center,
    ) {
        Text(digit.toString(), style = StoredTheme.typography.pinDigit, color = if (enabled) c.ink else c.disabledInk)
    }
}

@Composable
private fun IconKey(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val c = StoredTheme.colors
    Box(
        modifier =
            Modifier
                .size(KeySize)
                .clip(CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (enabled) c.ink else c.disabledInk
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
    }
}

/**
 * Dots for the digits typed so far (REQ-3.2). With [slots] (the lock screen, which knows the PIN length,
 * ADR-11) exactly that many; otherwise at least [PinBuffer.MIN_LENGTH], more as the PIN grows.
 * TalkBack hears the count only, never a digit (REQ-10.3).
 */
@Composable
fun PinDots(
    count: Int,
    modifier: Modifier = Modifier,
    slots: Int? = null,
) {
    val c = StoredTheme.colors
    val description =
        if (count == 0) {
            stringResource(R.string.pin_dots_empty)
        } else {
            pluralStringResource(R.plurals.pin_dots_entered, count, count)
        }
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description }.testTag("pin_dots"),
        horizontalArrangement = Arrangement.spacedBy(DotGap),
    ) {
        repeat(slots ?: maxOf(PinBuffer.MIN_LENGTH, count)) { i ->
            val filled = i < count
            Box(
                Modifier
                    .size(DotSize)
                    .clip(CircleShape)
                    .then(
                        if (filled) {
                            Modifier.background(c.ink)
                        } else {
                            Modifier.border(2.dp, c.dotEmpty, CircleShape)
                        },
                    ),
            )
        }
    }
}
