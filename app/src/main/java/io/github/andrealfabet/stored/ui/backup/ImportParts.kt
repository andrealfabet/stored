package io.github.andrealfabet.stored.ui.backup

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.backup.DocumentInfo
import io.github.andrealfabet.stored.ui.designsystem.NoteTone
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.WarningNote
import io.github.andrealfabet.stored.ui.editor.formatChangedAt

/** The chosen file: name, size and "Ganti" to pick another one (`ui-13`, REQ-28.3). */
@Composable
internal fun FileCard(
    file: DocumentInfo,
    enabled: Boolean,
    onChange: () -> Unit,
) {
    val c = StoredTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(StoredTheme.shapes.large)
            .background(c.surface)
            .border(1.dp, c.line, StoredTheme.shapes.large)
            .padding(start = StoredSpacing.m, end = StoredSpacing.xs, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(StoredTheme.shapes.small)
                .background(c.amberTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(StoredIcons.File, contentDescription = null, tint = c.amberInk, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                file.name,
                style = StoredTheme.typography.bodyStrong,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (file.size >= 0) {
                Text(
                    Formatter.formatShortFileSize(LocalContext.current, file.size),
                    style = StoredTheme.typography.caption,
                    color = c.ink3,
                )
            }
        }
        Box(
            Modifier
                .heightIn(min = StoredSpacing.minTouch)
                .clip(StoredTheme.shapes.small)
                .clickable(enabled = enabled, role = Role.Button, onClick = onChange)
                .padding(horizontal = StoredSpacing.s),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.import_change),
                style = StoredTheme.typography.button,
                color = if (enabled) c.ink else c.disabledInk,
            )
        }
    }
}

/** `ui-14`: what the file holds, what will happen, and the snapshot note (REQ-29.1). */
@Composable
internal fun SummaryContent(summary: ImportPhase.Summary) {
    val c = StoredTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(StoredTheme.shapes.large)
            .background(c.surface)
            .padding(horizontal = StoredSpacing.m, vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(vertical = StoredSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(StoredIcons.Check, contentDescription = null, tint = c.success, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.import_opened), style = StoredTheme.typography.bodyStrong, color = c.success)
        }
        SummaryRow(stringResource(R.string.import_created), formatChangedAt(summary.createdAt))
        SummaryRow(stringResource(R.string.import_entries), summary.entries.toString())
        SummaryRow(stringResource(R.string.import_versions), summary.versions.toString())
    }
    WarningNote(
        pluralStringResource(R.plurals.import_replace_warning, summary.currentEntries, summary.currentEntries),
        Modifier.fillMaxWidth(),
        tone = NoteTone.Danger,
    )
    WarningNote(
        stringResource(R.string.import_snapshot_note),
        Modifier.fillMaxWidth(),
        tone = NoteTone.Info,
        icon = StoredIcons.Shield,
    )
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
) {
    val c = StoredTheme.colors
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
    // The value goes under the label when a large font size leaves no room beside it (REQ-35.2).
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = StoredSpacing.s),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = StoredTheme.typography.body, color = c.ink2)
        Text(value, style = StoredTheme.typography.bodyStrong, color = c.ink)
    }
}
