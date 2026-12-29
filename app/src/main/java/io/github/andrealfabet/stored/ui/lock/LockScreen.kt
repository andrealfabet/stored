package io.github.andrealfabet.stored.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.sp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.FillOrScrollColumn
import io.github.andrealfabet.stored.ui.designsystem.PinDots
import io.github.andrealfabet.stored.ui.designsystem.PinKeypad
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredMark
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import java.util.Locale

private const val MILLIS_PER_SECOND = 1000L
private const val SECONDS_PER_MINUTE = 60L

/**
 * ui-03: "Stored terkunci", dots sized to the PIN and the keypad. Verifies on the last digit
 * (REQ-3.1 to REQ-3.4, REQ-3.12) and vibrates once per refused PIN.
 */
@Composable
fun LockScreen(
    state: LockUiState,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onBiometric: () -> Unit = {},
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.rejections) {
        if (state.rejections > 0) haptics.performHapticFeedback(HapticFeedbackType.Reject)
    }
    FillOrScrollColumn(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 88.dp, bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StoredMark(64.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.locked_title),
            style = t.heading,
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        if (state.status == LockUiState.Status.Cooldown) {
            Spacer(Modifier.height(16.dp))
            CooldownPill(state)
        } else {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(
                    if (state.biometricEnabled) R.string.lock_body_pin_or_biometric else R.string.lock_body_pin,
                ),
                style = t.body,
                color = c.ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(36.dp))
        PinDots(state.digitCount, slots = state.pinLength)
        Spacer(Modifier.height(12.dp))
        StatusLine(state)
        Spacer(Modifier.weight(1f))
        // The fingerprint key stays usable during a cooldown (REQ-3.7) and whenever the PIN is (REQ-4.6).
        PinKeypad(
            onDigit = onDigit,
            onDelete = onDelete,
            digitsEnabled = state.keypadEnabled,
            onBiometric = onBiometric.takeIf { state.biometricEnabled },
        )
    }
}

/** ui-04: "PIN salah 5 kali. Coba lagi dalam 0:30", counting down (REQ-3.7). */
@Composable
private fun CooldownPill(state: LockUiState) {
    val c = StoredTheme.colors
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .background(c.dangerTint, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("lock_cooldown"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(StoredIcons.Clock, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp))
        Text(
            pluralStringResource(
                R.plurals.lock_cooldown,
                state.failedAttempts,
                state.failedAttempts,
                formatMinutesSeconds(state.cooldownRemainingMillis),
            ),
            style = StoredTheme.typography.bodyStrong.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = c.danger,
        )
    }
}

@Composable
private fun StatusLine(state: LockUiState) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 20.dp)
            .testTag("lock_status")
            .semantics { liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) {
        val text =
            when (state.status) {
                LockUiState.Status.Verifying -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = c.ink, strokeWidth = 2.dp)
                        Text(stringResource(R.string.lock_verifying), style = t.caption, color = c.ink2)
                    }
                    return@Box
                }

                LockUiState.Status.WrongPin -> {
                    pluralStringResource(
                        R.plurals.lock_wrong_pin,
                        state.attemptsLeftBeforeCooldown,
                        state.attemptsLeftBeforeCooldown,
                    )
                }

                LockUiState.Status.Unavailable -> {
                    stringResource(R.string.lock_unavailable)
                }

                // The cooldown is in the pill under the title (ui-04); a fingerprint message may still show here.
                LockUiState.Status.Loading, LockUiState.Status.Idle, LockUiState.Status.Cooldown -> {
                    when (state.notice) {
                        LockUiState.Notice.BiometricChanged -> stringResource(R.string.lock_biometric_changed)
                        LockUiState.Notice.BiometricFailed -> stringResource(R.string.lock_biometric_failed)
                        LockUiState.Notice.None -> return@Box
                    }
                }
            }
        Text(text, style = t.caption, color = c.danger, textAlign = TextAlign.Center)
    }
}

/** 30_000 ms as "0:30", rounded up so the last second still reads 0:01. */
internal fun formatMinutesSeconds(millis: Long): String {
    val seconds = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
    return String.format(Locale.ROOT, "%d:%02d", seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
}
