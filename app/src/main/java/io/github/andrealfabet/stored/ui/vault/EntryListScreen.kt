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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.NoPersonalizedLearning
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredSnackbar
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/** Test tag of the list itself, and prefix of each row's tag. */
const val ENTRY_LIST_TAG = "entry_list"

fun entryRowTag(id: String) = "entry_row_$id"

/** The `vault` route over [vm]: collects its state and wires the screen to it. */
@Composable
fun EntryListRoute(
    vm: EntryListViewModel,
    onAddEntry: () -> Unit,
    onSettings: () -> Unit,
    onEdit: (String) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val copiedId by vm.copiedId.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val revealId by vm.revealId.collectAsStateWithLifecycle()
    val undo by vm.deletes.state.collectAsStateWithLifecycle()
    EntryListScreen(
        state,
        vm.query,
        onAddEntry = onAddEntry,
        onSettings = onSettings,
        copiedId = copiedId,
        notice = notice,
        onTap = vm::onTap,
        reveal = RevealActions(revealId, vm::onReveal, vm::readPassword, vm::copyNow, vm::onRevealClosed),
        onEdit = onEdit,
        onDelete = { vm.deletes.delete(listOf(it)) },
        undo = undo,
        onUndo = vm.deletes::undo,
    )
}

/**
 * The `vault` route (REQ-11.1, REQ-11.2, REQ-12): nothing while the first rows load, ui-05 without live entries,
 * ui-06 otherwise, with the search field over [query]. The "Urungkan" snackbar for [undo] shows over every state,
 * since deleting the last entry leads to ui-05 (REQ-16.2). Select mode, sort chip and drag arrive in 21.6 to 22.3.
 */
@Composable
fun EntryListScreen(
    state: EntryListUiState,
    query: TextFieldState,
    onAddEntry: () -> Unit,
    onSettings: () -> Unit,
    copiedId: String? = null,
    notice: ListNotice? = null,
    onTap: (String, TapTiming?) -> Unit = { _, _ -> },
    reveal: RevealActions = RevealActions(),
    onEdit: (String) -> Unit = {},
    onDelete: (String) -> Unit = {},
    undo: UndoDelete? = null,
    onUndo: () -> Unit = {},
) {
    val rows = RowsActions(copiedId, onTap, reveal, onEdit, onDelete)
    Box(Modifier.fillMaxSize()) {
        when (state) {
            EntryListUiState.Loading -> {
                Box(Modifier.fillMaxSize().background(StoredTheme.colors.background))
            }

            EntryListUiState.Empty -> {
                EmptyVaultScreen(onAddEntry, onSettings)
            }

            is EntryListUiState.Content -> {
                EntryList(query, notice, onAddEntry.takeIf { undo == null }, onSettings) {
                    EntryRows(state.rows, rows)
                }
            }

            EntryListUiState.NoMatch -> {
                EntryList(query, notice, onAddEntry.takeIf { undo == null }, onSettings) { NoMatch() }
            }
        }
        if (undo != null) {
            UndoSnackbar(undo, onUndo, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** "<judul> dihapus" with "Urungkan", where the Tambah button sits (ui-07). */
@Composable
private fun UndoSnackbar(
    undo: UndoDelete,
    onUndo: () -> Unit,
    modifier: Modifier,
) {
    val message =
        undo.title?.let { stringResource(R.string.undo_deleted_one, it) }
            ?: stringResource(R.string.undo_deleted_unknown)
    StoredSnackbar(
        message,
        modifier.safeDrawingPadding().fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        actionLabel = stringResource(R.string.undo_action),
        onAction = onUndo,
    )
}

/** What each row needs from the screen. */
private class RowsActions(
    val copiedId: String?,
    val onTap: (String, TapTiming?) -> Unit,
    val reveal: RevealActions,
    val onEdit: (String) -> Unit,
    val onDelete: (String) -> Unit,
)

@Composable
private fun EntryList(
    query: TextFieldState,
    notice: ListNotice?,
    onAddEntry: (() -> Unit)?,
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
            // Hidden while the Urungkan snackbar takes its place (ui-07).
            if (onAddEntry != null) {
                StoredButton(
                    text = stringResource(R.string.vault_add),
                    onClick = onAddEntry,
                    icon = StoredIcons.Plus,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 24.dp),
                )
            }
            if (notice != null) {
                StoredSnackbar(
                    stringResource(notice.message),
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 96.dp),
                )
            }
        }
    }
}

private val ListNotice.message: Int
    get() =
        when (this) {
            ListNotice.ReadFailed -> R.string.copy_read_failed
        }

@Composable
private fun EntryRows(
    rows: List<EntryListRow>,
    actions: RowsActions,
) {
    CopyAnnouncer(rows.firstOrNull { it.id == actions.copiedId }?.title)
    RevealFor(rows, actions.reveal)
    LazyColumn(
        Modifier.fillMaxSize().testTag(ENTRY_LIST_TAG),
        // Room under the last row for the Tambah button.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
    ) {
        itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
            EntryRowItem(
                row,
                first = index == 0,
                last = index == rows.lastIndex,
                copied = row.id == actions.copiedId,
                actions =
                    RowCallbacks(
                        onTap = { actions.onTap(row.id, it) },
                        onReveal = { actions.reveal.onOpen(row.id) },
                        onEdit = { actions.onEdit(row.id) },
                        onDelete = { actions.onDelete(row.id) },
                    ),
            )
        }
    }
}

/** What the "Lihat password" popup needs from the list (REQ-15). [openId] is the entry it is open for. */
class RevealActions(
    val openId: String? = null,
    val onOpen: (String) -> Unit = {},
    val read: suspend (String) -> CharArray? = { null },
    val onCopy: (String) -> Unit = {},
    val onClose: () -> Unit = {},
)

/** The popup for [RevealActions.openId], closed if that entry is no longer in the list. */
@Composable
private fun RevealFor(
    rows: List<EntryListRow>,
    reveal: RevealActions,
) {
    val id = reveal.openId ?: return
    val row = rows.firstOrNull { it.id == id }
    if (row == null) {
        LaunchedEffect(id) { reveal.onClose() }
        return
    }
    key(id) {
        RevealPasswordDialog(
            row,
            read = { reveal.read(id) },
            onCopy = { reveal.onCopy(id) },
            onClose = reveal.onClose,
        )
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
