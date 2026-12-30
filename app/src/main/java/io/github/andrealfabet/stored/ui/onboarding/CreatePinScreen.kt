package io.github.andrealfabet.stored.ui.onboarding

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/** ui-01: "Buat PIN" and, with another title, "Ulangi PIN" (REQ-1.1 to REQ-1.5, REQ-1.7). */
@Composable
fun CreatePinScreen(
    state: CreatePinUiState,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onContinue: () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    val confirming = state.step == CreatePinUiState.Step.Confirm
    FillOrScrollColumn(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 24.dp),
    ) {
        Text(stringResource(R.string.onboarding_step_1).uppercase(), style = t.label, color = c.ink3)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(if (confirming) R.string.confirm_pin_title else R.string.create_pin_title),
            style = t.display,
            color = c.ink,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(if (confirming) R.string.confirm_pin_body else R.string.create_pin_body),
            style = t.body,
            color = c.ink2,
        )
        Spacer(Modifier.height(40.dp))
        PinDots(state.digitCount, Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(12.dp))
        StatusLine(state)
        Spacer(Modifier.weight(1f))
        PinKeypad(
            onDigit = onDigit,
            onDelete = onDelete,
            digitsEnabled = state.keypadEnabled,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(24.dp))
        StoredButton(
            text = stringResource(R.string.action_continue),
            onClick = onContinue,
            enabled = state.canContinue,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StatusLine(state: CreatePinUiState) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 20.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) {
        if (state.step == CreatePinUiState.Step.Creating) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = c.ink, strokeWidth = 2.dp)
                Text(stringResource(R.string.creating_vault), style = t.caption, color = c.ink2)
            }
            return@Box
        }
        val (text, color) =
            when {
                state.mismatch -> R.string.pin_mismatch to c.danger
                state.failed -> R.string.create_vault_failed to c.danger
                state.atMaxLength -> R.string.create_pin_max to c.ink3
                state.step == CreatePinUiState.Step.Create -> R.string.create_pin_hint to c.ink3
                else -> return@Box
            }
        Text(stringResource(text), style = t.caption, color = color, textAlign = TextAlign.Center)
    }
}
