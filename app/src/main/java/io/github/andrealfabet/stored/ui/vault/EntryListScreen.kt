package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/** Test tag of the list itself, and prefix of each row's tag. */
const val ENTRY_LIST_TAG = "entry_list"

fun entryRowTag(id: String) = "entry_row_$id"

private val CARD_RADIUS = 20.dp

/**
 * The `vault` route (REQ-11.1, REQ-11.2): nothing while the first rows load, ui-05 without live entries, ui-06
 * otherwise. Search, sort chip and row gestures arrive in later tasks (21.2 to 22.3).
 */
@Composable
fun EntryListScreen(
    state: EntryListUiState,
    onAddEntry: () -> Unit,
    onSettings: () -> Unit,
) {
    when (state) {
        EntryListUiState.Loading -> Box(Modifier.fillMaxSize().background(StoredTheme.colors.background))
        EntryListUiState.Empty -> EmptyVaultScreen(onAddEntry, onSettings)
        is EntryListUiState.Content -> EntryList(state.rows, onAddEntry, onSettings)
    }
}

@Composable
private fun EntryList(
    rows: List<EntryListRow>,
    onAddEntry: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(StoredTheme.colors.background)
            .safeDrawingPadding(),
    ) {
        VaultHeader(onSettings)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize().testTag(ENTRY_LIST_TAG),
                // Room under the last row for the Tambah button.
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
            ) {
                itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                    EntryRowItem(row, first = index == 0, last = index == rows.lastIndex)
                }
            }
            StoredButton(
                text = stringResource(R.string.vault_add),
                onClick = onAddEntry,
                icon = StoredIcons.Plus,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 24.dp),
            )
        }
    }
}

/** 72 dp row in the white card: avatar letter, title, "username · host", and the copy glyph. */
@Composable
private fun EntryRowItem(
    row: EntryListRow,
    first: Boolean,
    last: Boolean,
) {
    val c = StoredTheme.colors
    val shape =
        RoundedCornerShape(
            topStart = if (first) CARD_RADIUS else 0.dp,
            topEnd = if (first) CARD_RADIUS else 0.dp,
            bottomStart = if (last) CARD_RADIUS else 0.dp,
            bottomEnd = if (last) CARD_RADIUS else 0.dp,
        )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .testTag(entryRowTag(row.id)),
    ) {
        Row(
            Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Avatar(row)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    row.title,
                    style = StoredTheme.typography.bodyStrong,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    row.subtitle ?: stringResource(R.string.entry_no_username),
                    style = StoredTheme.typography.secondary,
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(StoredIcons.Copy, contentDescription = null, tint = c.dotEmpty, modifier = Modifier.size(20.dp))
        }
        if (!last) {
            Box(
                Modifier
                    .padding(start = 70.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(c.line),
            )
        }
    }
}

@Composable
private fun Avatar(row: EntryListRow) {
    val avatars = StoredTheme.colors.avatars
    val (background, letter) = avatars[row.tint % avatars.size]
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            row.initial,
            style = StoredTheme.typography.heading.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = letter,
        )
    }
}
