package io.github.andrealfabet.stored.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.ButtonVariant
import io.github.andrealfabet.stored.ui.designsystem.FillOrScrollColumn
import io.github.andrealfabet.stored.ui.designsystem.NoteTone
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.WarningNote

/** ui-02: "Buka dengan sidik jari?" (REQ-2.1, REQ-2.3, REQ-2.5). */
@Composable
fun BiometricOfferScreen(
    state: BiometricOfferState,
    onEnable: () -> Unit,
    onLater: () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    val idle = state == BiometricOfferState.Offer
    FillOrScrollColumn(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 24.dp),
    ) {
        Text(stringResource(R.string.onboarding_step_2).uppercase(), style = t.label, color = c.ink3)
        Box(
            Modifier
                .padding(top = 64.dp, bottom = 36.dp)
                .size(144.dp)
                .clip(CircleShape)
                .background(c.amberTint)
                .align(Alignment.CenterHorizontally),
            contentAlignment = Alignment.Center,
        ) {
            Icon(StoredIcons.Fingerprint, contentDescription = null, tint = c.amberInk, modifier = Modifier.size(72.dp))
        }
        Text(
            stringResource(R.string.biometric_offer_title),
            style = t.display,
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.biometric_offer_body),
            style = t.body,
            color = c.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        WarningNote(
            stringResource(R.string.biometric_offer_note),
            tone = NoteTone.Info,
            icon = StoredIcons.Shield,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.weight(1f))
        Actions(idle, onEnable, onLater)
    }
}

@Composable
private fun Actions(
    enabled: Boolean,
    onEnable: () -> Unit,
    onLater: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StoredButton(
            stringResource(R.string.biometric_enable),
            onEnable,
            enabled = enabled,
            icon = StoredIcons.Fingerprint,
            modifier = Modifier.fillMaxWidth(),
        )
        StoredButton(
            stringResource(R.string.action_later),
            onLater,
            enabled = enabled,
            variant = ButtonVariant.Text,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
