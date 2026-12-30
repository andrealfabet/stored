package io.github.andrealfabet.stored.ui.vault

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.domain.SortMode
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
    val selected by vm.selection.state.collectAsStateWithLifecycle()
    val sortMode by vm.order.mode.collectAsStateWithLifecycle()
    val orderUndo by vm.order.undo.collectAsStateWithLifecycle()
    val content = state as? EntryListUiState.Content
    // A new delete takes the snackbar's place; the order change then stays.
    LaunchedEffect(undo) { if (undo != null) vm.order.dismissUndo() }
    // Rows can only be selected in the list itself; anything else ends the mode.
    LaunchedEffect(content == null, selected == null) {
        if (content == null && selected != null) vm.selection.clear()
    }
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
        onLongPress = vm.selection::start,
        order = SortUi(sortMode, vm.order::choose, vm.order::dropped, orderUndo != null, vm.order::undo),
        selection =
            selected?.let { ids ->
                SelectionUi(
                    selected = ids,
                    onCancel = vm.selection::clear,
                    onSelectAll = { vm.selection.selectAll(content?.rows.orEmpty().map { it.id }) },
                    onDelete = vm::deleteSelected,
                )
            },
    )
}

/**
 * The `vault` route (REQ-11.1, REQ-11.2, REQ-12): nothing while the first rows load, ui-05 without live entries,
 * ui-06 otherwise, with the search field over [query]. The "Urungkan" snackbar for [undo] shows over every state,
 * since deleting the last entry leads to ui-05 (REQ-16.2). The "Urutan" chip opens the order sheet (REQ-18.1).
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
    onLongPress: (String) -> Unit = {},
    selection: SelectionUi? = null,
    order: SortUi = SortUi(),
) {
    // While searching, rows cannot be dragged or moved; a long press still selects (REQ-18.8).
    val searching = query.text.isNotEmpty()
    val rows =
        RowsActions(
            copiedId,
            selection?.selected,
            onTap,
            reveal,
            RowEvents(onEdit, onDelete, onLongPress, order.onDropped.takeUnless { searching }),
        )
    val snackbar = undo != null || order.changed
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)
    BackHandler(enabled = selection != null) { selection?.onCancel?.invoke() }
    Box(Modifier.fillMaxSize()) {
        when (state) {
            EntryListUiState.Loading -> {
                Box(Modifier.fillMaxSize().background(StoredTheme.colors.background))
            }

            EntryListUiState.Empty -> {
                EmptyVaultScreen(onAddEntry, onSettings)
                // An imported backup may hold no entries; its message still shows (REQ-29.6).
                if (notice != null) NoticeSnackbar(notice, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
            }

            is EntryListUiState.Content -> {
                val dragging = reorder.draggingId != null
                val add = onAddEntry.takeIf { !snackbar && !dragging }
                EntryList(query, notice, add, onSettings, order, selection) {
                    EntryRows(state.rows, rows, listState, reorder)
                    if (dragging) ReorderHint(Modifier.align(Alignment.BottomCenter))
                }
            }

            EntryListUiState.NoMatch -> {
                EntryList(query, notice, onAddEntry.takeIf { !snackbar }, onSettings, order) { NoMatch() }
            }
        }
        when {
            // The newest of the two takes the place: a delete dismisses the order change (see EntryListRoute).
            order.changed -> {
                val message = stringResource(R.string.order_changed)
                BottomSnackbar(message, order.onUndoChange, Modifier.align(Alignment.BottomCenter))
            }

            undo != null -> {
                UndoSnackbar(undo, onUndo, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** Swipe and long-press outcomes of a row, by entry id. */
private class RowEvents(
    val onEdit: (String) -> Unit,
    val onDelete: (String) -> Unit,
    val onLongPress: (String) -> Unit,
    /** Null while rows cannot be reordered (searching). */
    val onDropped: ((List<String>) -> Unit)?,
)

/** What each row needs from the screen. [selected] holds the selected ids in select mode, else null. */
private class RowsActions(
    val copiedId: String?,
    val selected: Set<String>?,
    val onTap: (String, TapTiming?) -> Unit,
    val reveal: RevealActions,
    val events: RowEvents,
)

@Composable
private fun EntryList(
    query: TextFieldState,
    notice: ListNotice?,
    onAddEntry: (() -> Unit)?,
    onSettings: () -> Unit,
    order: SortUi,
    selection: SelectionUi? = null,
    body: @Composable BoxScope.() -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .background(StoredTheme.colors.background)
            .safeDrawingPadding(),
    ) {
        if (selection == null) {
            VaultHeader(onSettings)
            SearchField(query, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
            SortChip(order.mode, onClick = { sorting = true }, Modifier.padding(start = 16.dp, bottom = 6.dp))
            if (sorting) {
                SortSheet(
                    order.mode,
                    onChoose = {
                        sorting = false
                        order.onChoose(it)
                    },
                    onDismiss = { sorting = false },
                )
            }
        } else {
            // The search stays applied while hidden, so "Pilih semua" takes only its results (REQ-17.6).
            SelectionBar(selection.selected.size, selection.onCancel, selection.onSelectAll)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            body()
            // Hidden while the Urungkan snackbar takes its place (ui-07), and in select mode (ui-08).
            if (onAddEntry != null && selection == null) {
                StoredButton(
                    text = stringResource(R.string.vault_add),
                    onClick = onAddEntry,
                    icon = StoredIcons.Plus,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 24.dp),
                )
            }
            if (notice != null) NoticeSnackbar(notice, Modifier.align(Alignment.BottomCenter))
        }
        if (selection != null) {
            DeleteSelectedBar(selection.selected.size, onDelete = { confirming = true })
            if (confirming) {
                ConfirmDeleteSelected(
                    selection.selected.size,
                    onConfirm = {
                        confirming = false
                        selection.onDelete()
                    },
                    onDismiss = { confirming = false },
                )
            }
        }
    }
}

/** A message without action, above where the Tambah button sits. */
@Composable
private fun NoticeSnackbar(
    notice: ListNotice,
    modifier: Modifier,
) {
    StoredSnackbar(
        stringResource(notice.message),
        modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 96.dp),
    )
}

private val ListNotice.message: Int
    get() =
        when (this) {
            ListNotice.ReadFailed -> R.string.copy_read_failed
            ListNotice.VaultRestored -> R.string.vault_restored
            ListNotice.ImportUndone -> R.string.import_undone
        }

@Composable
private fun EntryRows(
    rows: List<EntryListRow>,
    actions: RowsActions,
    listState: LazyListState,
    reorder: ReorderState,
) {
    CopyAnnouncer(rows.firstOrNull { it.id == actions.copiedId }?.title)
    var moved by remember { mutableStateOf<Pair<String, Int>?>(null) }
    MoveAnnouncer(moved)
    val announce: (EntryListRow, Int) -> Unit = { row, position -> moved = row.title to position }
    RevealFor(rows, actions.reveal)
    LaunchedEffect(rows) { reorder.settled(rows.map { it.id }) }
    val byId = rows.associateBy { it.id }
    val shown = reorder.order?.mapNotNull { byId[it] }?.takeIf { it.size == rows.size } ?: rows
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .testTag(ENTRY_LIST_TAG)
                .pointerInput(reorder) {
                    // Observe only, before the rows: the drag reads the finger here (ADR-13).
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.firstOrNull()?.let { reorder.pointerAt(it.position.y) }
                        }
                    }
                },
            state = listState,
            // Room under the last row for the Tambah button.
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        ) {
            itemsIndexed(shown, key = { _, row -> row.id }) { index, row ->
                ListItem(row, index, { shown.map { it.id } }, actions, reorder, announce)
            }
        }
        // The lifted row is drawn over the list at the finger, apart from its slot (ui-16, ADR-13).
        val liftedRow = reorder.draggingId?.let(byId::get)
        if (liftedRow != null) {
            LiftedRow(liftedRow, top = { reorder.liftedTop }, Modifier.padding(horizontal = 16.dp))
        }
    }
}

private val SLIDE = tween<IntOffset>(durationMillis = 150, easing = LinearOutSlowInEasing)

/**
 * One row of the list, with its drag hooks and its TalkBack moves; [ids] gives the order on screen. A move acts
 * like a drag by one place (REQ-18.9) and [announce]s the row's new position.
 */
@Composable
private fun LazyItemScope.ListItem(
    row: EntryListRow,
    index: Int,
    ids: () -> List<String>,
    actions: RowsActions,
    reorder: ReorderState,
    announce: (EntryListRow, Int) -> Unit,
) {
    // Reordering is off in select mode (REQ-16.8) and while searching (REQ-18.8).
    val drop = actions.events.onDropped.takeIf { actions.selected == null }
    val count = ids().size

    fun move(by: Int): (() -> Unit)? =
        drop?.takeIf { index + by in 0 until count }?.let { onDropped ->
            {
                val order = ids().toMutableList().apply { add(index + by, removeAt(index)) }
                onDropped(order)
                announce(row, index + by + 1)
            }
        }
    EntryRowItem(
        row,
        first = index == 0,
        last = index == count - 1,
        copied = row.id == actions.copiedId,
        actions =
            RowCallbacks(
                onTap = { actions.onTap(row.id, it) },
                onReveal = { actions.reveal.onOpen(row.id) },
                onEdit = { actions.events.onEdit(row.id) },
                onDelete = { actions.events.onDelete(row.id) },
                onLongPress = { actions.events.onLongPress(row.id) },
                moves = RowMoves(up = move(-1), down = move(1)),
            ),
        selected = actions.selected?.let { row.id in it },
        drag =
            RowDrag(
                handlers =
                    drop?.let { onDropped ->
                        RowDragHandlers(
                            onStart = { reorder.start(row.id, ids()) },
                            onEnd = { reorder.end()?.let(onDropped) },
                        )
                    },
                lifted = reorder.draggingId == row.id,
            ),
        // Rows, and the lifted row's empty slot, slide to make room: short and quick, so they keep up with the finger.
        modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = SLIDE),
    )
}

/** The saved list order and how to change it (REQ-18.1 to REQ-18.4). */
class SortUi(
    val mode: SortMode = SortMode.DEFAULT,
    val onChoose: (SortMode) -> Unit = {},
    /** A drag ended with the rows in this order (REQ-18.6). */
    val onDropped: (List<String>) -> Unit = {},
    /** "Urutan diubah ke Manual" is on screen (REQ-18.7). */
    val changed: Boolean = false,
    val onUndoChange: () -> Unit = {},
)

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
