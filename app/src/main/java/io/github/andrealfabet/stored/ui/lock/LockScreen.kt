package io.github.andrealfabet.stored.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import io.github.andrealfabet.stored.ui.designsystem.PinDots
import io.github.andrealfabet.stored.ui.designsystem.PinKeypad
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
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.rejections) {
        if (state.rejections > 0) haptics.performHapticFeedback(HapticFeedbackType.Reject)
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .padding(start = 24.dp, end = 24.dp, top = 88.dp, bottom = 40.dp),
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
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.lock_body_pin),
            style = t.body,
            color = c.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(36.dp))
        PinDots(state.digitCount, slots = state.pinLength)
        Spacer(Modifier.height(12.dp))
        StatusLine(state)
        Spacer(Modifier.weight(1f))
        PinKeypad(onDigit = onDigit, onDelete = onDelete, digitsEnabled = state.keypadEnabled)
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

                LockUiState.Status.Cooldown -> {
                    stringResource(R.string.lock_cooldown, formatMinutesSeconds(state.cooldownRemainingMillis))
                }

                LockUiState.Status.Unavailable -> {
                    stringResource(R.string.lock_unavailable)
                }

                LockUiState.Status.Loading, LockUiState.Status.Idle -> {
                    return@Box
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
