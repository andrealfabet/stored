package io.github.andrealfabet.stored.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredMark
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/**
 * Header of ui-03 only. Task 12.1 replaces it with the lock screen (keypad, fingerprint, cooldown); until
 * then a locked vault cannot be opened from the UI.
 */
@Composable
fun LockedPlaceholder() {
    val c = StoredTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding()
            .padding(start = 24.dp, end = 24.dp, top = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StoredMark(64.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.locked_title),
            style = StoredTheme.typography.heading,
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
    }
}
