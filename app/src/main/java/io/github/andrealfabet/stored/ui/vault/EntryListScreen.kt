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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.NoPersonalizedLearning
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/** Test tag of the list itself, and prefix of each row's tag. */
const val ENTRY_LIST_TAG = "entry_list"

fun entryRowTag(id: String) = "entry_row_$id"

private val CARD_RADIUS = 20.dp

/**
 * The `vault` route (REQ-11.1, REQ-11.2, REQ-12): nothing while the first rows load, ui-05 without live entries,
 * ui-06 otherwise, with the search field over [query]. Sort chip and row gestures arrive in later tasks (21.3 to
 * 22.3).
 */
@Composable
fun EntryListScreen(
    state: EntryListUiState,
    query: TextFieldState,
    onAddEntry: () -> Unit,
    onSettings: () -> Unit,
) {
    when (state) {
        EntryListUiState.Loading -> Box(Modifier.fillMaxSize().background(StoredTheme.colors.background))
        EntryListUiState.Empty -> EmptyVaultScreen(onAddEntry, onSettings)
        is EntryListUiState.Content -> EntryList(query, onAddEntry, onSettings) { EntryRows(state.rows) }
        EntryListUiState.NoMatch -> EntryList(query, onAddEntry, onSettings) { NoMatch() }
    }
}

@Composable
private fun EntryList(
    query: TextFieldState,
    onAddEntry: () -> Unit,
    onSettings: () -> Unit,
    body: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(StoredTheme.colors.background)
            .safeDrawingPadding(),
    ) {
        VaultHeader(onSettings)
        SearchField(query, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            body()
            StoredButton(
                text = stringResource(R.string.vault_add),
                onClick = onAddEntry,
                icon = StoredIcons.Plus,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun EntryRows(rows: List<EntryListRow>) {
    LazyColumn(
        Modifier.fillMaxSize().testTag(ENTRY_LIST_TAG),
        // Room under the last row for the Tambah button.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
    ) {
        itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
            EntryRowItem(row, first = index == 0, last = index == rows.lastIndex)
        }
    }
}

/** Shown in place of the list when the search matches nothing (REQ-12.4). */
@Composable
private fun NoMatch() {
    Text(
        stringResource(R.string.search_no_match),
        style = StoredTheme.typography.body,
        color = StoredTheme.colors.ink2,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
    )
}

/**
 * ui-06 search field: 48 dp, filled, search glyph, hint "Cari judul, URL, atau username" and a clear button while
 * there is text. Titles typed here are kept out of the keyboard's learning ([NoPersonalizedLearning], ADR-16).
 */
@Composable
private fun SearchField(
    query: TextFieldState,
    modifier: Modifier = Modifier,
) {
    val c = StoredTheme.colors
    val label = stringResource(R.string.search_label)
    val hint = stringResource(R.string.search_hint)
    val keyboard = LocalSoftwareKeyboardController.current
    NoPersonalizedLearning {
        BasicTextField(
            state = query,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = StoredTheme.typography.input.copy(color = c.ink),
            cursorBrush = SolidColor(c.ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { keyboard?.hide() },
            modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
            decorator = { inner ->
                Row(
                    Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.field)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(StoredIcons.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(20.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.text.isEmpty()) {
                            Text(hint, style = StoredTheme.typography.input, color = c.ink3)
                        }
                        inner()
                    }
                    if (query.text.isNotEmpty()) {
                        StoredIconButton(
                            icon = StoredIcons.Close,
                            contentDescription = stringResource(R.string.search_clear),
                            onClick = { query.clearText() },
                        )
                    }
                }
            },
        )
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
