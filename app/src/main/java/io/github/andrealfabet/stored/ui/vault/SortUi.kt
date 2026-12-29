package io.github.andrealfabet.stored.ui.vault

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureBottomSheet

/** Test tag of the "Urutkan daftar" sheet's content. */
const val SORT_SHEET_TAG = "sort_sheet"
const val SORT_CHIP_TAG = "sort_chip"

/** Label, note and icon of each order in the sheet (ui-17). */
private class SortLook(
    @param:StringRes val label: Int,
    @param:StringRes val note: Int,
    val icon: ImageVector,
)

private fun SortMode.look(): SortLook =
    when (this) {
        SortMode.AZ -> SortLook(R.string.sort_az, R.string.sort_az_note, StoredIcons.SortAz)
        SortMode.ZA -> SortLook(R.string.sort_za, R.string.sort_za_note, StoredIcons.SortZa)
        SortMode.RECENT -> SortLook(R.string.sort_recent, R.string.sort_recent_note, StoredIcons.Clock)
        SortMode.MANUAL -> SortLook(R.string.sort_manual, R.string.sort_manual_note, StoredIcons.Sort)
    }

/** "Urutan: <mode>" under the search field (ui-06, REQ-18.1); TalkBack: "Ubah urutan, saat ini <mode>". */
@Composable
internal fun SortChip(
    mode: SortMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = StoredTheme.colors
    val name = stringResource(mode.look().label)
    val label = stringResource(R.string.sort_chip_label, name)
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            // 48 dp touch target around the 36 dp chip (REQ-21).
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(SORT_CHIP_TAG),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .height(36.dp)
                .clip(shape)
                .background(c.surface)
                .border(1.dp, c.line, shape)
                .padding(start = 12.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(StoredIcons.Sort, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.sort_chip, name),
                style = StoredTheme.typography.secondary.copy(fontWeight = FontWeight.Medium),
                color = c.ink,
                // The chip's own label says it in full.
                modifier = Modifier.clearAndSetSemantics {},
            )
            Icon(StoredIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * "Urutkan daftar" (ui-17, REQ-18.1, REQ-18.2) in a [SecureBottomSheet], so its window has FLAG_SECURE. A choice
 * applies at once and closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class) // SecureBottomSheet takes Material's experimental SheetState.
@Composable
internal fun SortSheet(
    selected: SortMode,
    onChoose: (SortMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = StoredTheme.colors
    SecureBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 28.dp).testTag(SORT_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.sort_title),
                style = StoredTheme.typography.title.copy(fontSize = 20.sp, lineHeight = 26.sp),
                color = c.ink,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SortMode.entries.forEach { mode ->
                    SortOption(mode, mode == selected) { onChoose(mode) }
                }
            }
            Text(
                stringResource(R.string.sort_footer),
                style = StoredTheme.typography.caption,
                color = c.ink3,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
    }
}

@Composable
private fun SortOption(
    mode: SortMode,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = StoredTheme.colors
    val look = mode.look()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) c.selectedRow else c.surface)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) c.amberTint else c.field),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                look.icon,
                contentDescription = null,
                tint = if (selected) c.amberInk else c.ink2,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(look.label), style = StoredTheme.typography.bodyStrong, color = c.ink)
            Text(stringResource(look.note), style = StoredTheme.typography.caption, color = c.ink3)
        }
        RadioMark(selected)
    }
}

/** 22 dp radio: grey ring, or ink ring with an ink dot. */
@Composable
private fun RadioMark(selected: Boolean) {
    val c = StoredTheme.colors
    Box(
        Modifier.size(22.dp).border(2.dp, if (selected) c.ink else c.dotEmpty, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(12.dp).clip(CircleShape).background(c.ink))
    }
}
