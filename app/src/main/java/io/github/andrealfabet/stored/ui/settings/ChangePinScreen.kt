package io.github.andrealfabet.stored.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.FillOrScrollColumn
import io.github.andrealfabet.stored.ui.designsystem.PinDots
import io.github.andrealfabet.stored.ui.designsystem.PinKeypad
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.lock.formatMinutesSeconds
import io.github.andrealfabet.stored.ui.settings.ChangePinUiState.Message
import io.github.andrealfabet.stored.ui.settings.ChangePinUiState.Step

/**
 * Ganti PIN (REQ-9.2, REQ-9.3). No artboard of its own: the old PIN uses the lock screen's pattern (ui-03, dots
 * sized to the PIN, checked on the last digit) and the new PIN the "Buat PIN" pattern (ui-01, with Lanjut).
 */
@Composable
fun ChangePinScreen(
    state: ChangePinUiState,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.rejections) {
        if (state.rejections > 0) haptics.performHapticFeedback(HapticFeedbackType.Reject)
    }
    val (title, body) =
        when (state.step) {
            Step.NewPin -> R.string.change_pin_new_title to R.string.change_pin_new_body
            Step.ConfirmNewPin, Step.Rewrapping -> R.string.change_pin_confirm_title to R.string.confirm_pin_body
            else -> R.string.change_pin_old_title to R.string.change_pin_old_body
        }
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .padding(bottom = 24.dp),
    ) {
        Row(Modifier.height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            StoredIconButton(StoredIcons.Back, stringResource(R.string.action_back), onBack, tint = c.ink)
        }
        FillOrScrollColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 24.dp)) {
            Text(stringResource(title), style = t.display, color = c.ink, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            Text(stringResource(body), style = t.body, color = c.ink2)
            Spacer(Modifier.height(40.dp))
            val oldStep = state.step in setOf(Step.OldPin, Step.Verifying, Step.Loading, Step.Unavailable)
            PinDots(
                state.digitCount,
                Modifier.align(Alignment.CenterHorizontally),
                slots = state.oldPinLength.takeIf { oldStep },
            )
            Spacer(Modifier.height(12.dp))
            StatusLine(state)
            Spacer(Modifier.weight(1f))
            PinKeypad(
                onDigit = onDigit,
                onDelete = onDelete,
                digitsEnabled = state.keypadEnabled,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            if (!oldStep) {
                Spacer(Modifier.height(24.dp))
                StoredButton(
                    text = stringResource(R.string.action_continue),
                    onClick = onContinue,
                    enabled = state.canContinue,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun StatusLine(state: ChangePinUiState) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 20.dp)
            .testTag("change_pin_status")
            .semantics { liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) {
        if (state.step == Step.Verifying || state.step == Step.Rewrapping) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = c.ink, strokeWidth = 2.dp)
                val busy = if (state.step == Step.Verifying) R.string.lock_verifying else R.string.change_pin_saving
                Text(stringResource(busy), style = t.caption, color = c.ink2)
            }
            return@Box
        }
        val text =
            when {
                state.step == Step.Unavailable -> {
                    stringResource(R.string.lock_unavailable)
                }

                state.message == Message.WrongPin -> {
                    pluralStringResource(
                        R.plurals.lock_wrong_pin,
                        state.attemptsLeftBeforeCooldown,
                        state.attemptsLeftBeforeCooldown,
                    )
                }

                state.message == Message.Cooldown -> {
                    pluralStringResource(
                        R.plurals.lock_cooldown,
                        state.failedAttempts,
                        state.failedAttempts,
                        formatMinutesSeconds(state.cooldownRemainingMillis),
                    )
                }

                state.message == Message.Mismatch -> {
                    stringResource(R.string.pin_mismatch)
                }

                state.message == Message.Failed -> {
                    stringResource(R.string.change_pin_failed)
                }

                else -> {
                    return@Box
                }
            }
        Text(text, style = t.caption, color = c.danger, textAlign = TextAlign.Center)
    }
}
