package io.github.andrealfabet.stored.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.editor.formatChangedAt

/** Test tag of the "Batalkan import terakhir" row. */
const val UNDO_IMPORT_ROW_TAG = "settings_undo_import"

/** Test tag of the "Tentang Stored" row. */
const val ABOUT_ROW_TAG = "settings_about"

/** 64 dp bar of Settings and its sub-screens: Kembali and the title. */
@Composable
internal fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
) {
    val c = StoredTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StoredIconButton(StoredIcons.Back, stringResource(R.string.action_back), onBack, tint = c.ink)
        Text(
            title,
            style = StoredTheme.typography.title,
            color = c.ink,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** Section title in small capitals, read by TalkBack as a heading. */
@Composable
internal fun SectionHeading(text: String) {
    Text(
        text.uppercase(),
        style = StoredTheme.typography.label,
        color = StoredTheme.colors.ink3,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp).semantics { heading() },
    )
}

/** ui-11 "Data": Backup vault, Import backup, and "Batalkan import terakhir" while a snapshot exists. */
@Composable
internal fun DataCard(actions: DataActions) {
    SettingsCard {
        SettingsRow(
            icon = StoredIcons.Upload,
            title = stringResource(R.string.settings_backup),
            subtitle = stringResource(R.string.settings_backup_hint),
            onClick = actions.onBackup,
            tag = "settings_backup",
        ) { Chevron() }
        RowDivider()
        SettingsRow(
            icon = StoredIcons.Download,
            title = stringResource(R.string.settings_import),
            subtitle = stringResource(R.string.settings_import_hint),
            onClick = actions.onImport,
            tag = "settings_import",
        ) { if (actions.onImport != null) Chevron() }
        actions.undoImport?.let { undo ->
            RowDivider()
            SettingsRow(
                icon = StoredIcons.Undo,
                title = stringResource(R.string.settings_undo_import),
                subtitle = stringResource(R.string.settings_undo_import_hint, formatChangedAt(undo.since)),
                onClick = undo.onClick,
                tag = UNDO_IMPORT_ROW_TAG,
            ) { if (undo.onClick != null) Chevron() }
        }
    }
}

/** "Tentang": one row that opens "Tentang Stored" (REQ-36.6). */
@Composable
internal fun AboutCard(onAbout: () -> Unit) {
    SettingsCard {
        SettingsRow(
            icon = StoredIcons.Info,
            title = stringResource(R.string.about_title),
            onClick = onAbout,
            tag = ABOUT_ROW_TAG,
        ) { Chevron() }
    }
}

/** White card with 20 dp corners that holds a section's rows. */
@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(StoredTheme.colors.surface),
    ) { content() }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    tag: String? = null,
    trailing: @Composable () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.ink2, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = t.body, fontWeight = FontWeight.Medium, color = c.ink)
            if (subtitle != null) Text(subtitle, style = t.caption, color = c.ink3)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { trailing() }
    }
}

@Composable
internal fun Chevron() {
    Icon(
        StoredIcons.ChevronRight,
        contentDescription = null,
        tint = StoredTheme.colors.ink3,
        modifier = Modifier.size(18.dp),
    )
}

@Composable
internal fun RowDivider() {
    Spacer(
        Modifier
            .padding(start = 52.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(StoredTheme.colors.line),
    )
}
