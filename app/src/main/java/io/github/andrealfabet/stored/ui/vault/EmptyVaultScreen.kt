package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import io.github.andrealfabet.stored.ui.designsystem.FillOrScrollColumn
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredMark
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/** ui-05: the vault without live entries (REQ-10.2, REQ-11.2). */
@Composable
fun EmptyVaultScreen(
    onAddEntry: () -> Unit,
    onSettings: () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .safeDrawingPadding(),
    ) {
        VaultHeader(onSettings)
        FillOrScrollColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 32.dp, end = 32.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(c.surface)
                    .border(1.dp, c.line, RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(StoredIcons.Key, contentDescription = null, tint = c.ink2, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.vault_empty_title),
                style = t.title,
                color = c.ink,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.vault_empty_body),
                style = t.body,
                color = c.ink2,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            StoredButton(stringResource(R.string.vault_add_entry), onAddEntry, icon = StoredIcons.Plus)
        }
    }
}

/** 64 dp bar of ui-05 and ui-06: the mark, "Stored", and Pengaturan. */
@Composable
internal fun VaultHeader(onSettings: () -> Unit) {
    val c = StoredTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoredMark(32.dp)
        Spacer(Modifier.size(12.dp))
        Text(
            "Stored",
            style = StoredTheme.typography.title,
            color = c.ink,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        StoredIconButton(StoredIcons.Settings, stringResource(R.string.settings), onSettings, tint = c.ink)
    }
}
