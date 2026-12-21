package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.ListOrder
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.util.Locale

sealed interface EntryListUiState {
    data object Loading : EntryListUiState

    /** No live entry: ui-05 (REQ-11.2). */
    data object Empty : EntryListUiState

    /** ui-06 (REQ-11.1). */
    data class Content(
        val rows: List<EntryListRow>,
    ) : EntryListUiState

    /** Live entries exist but none matches the search (REQ-12.4). */
    data object NoMatch : EntryListUiState
}

/**
 * The entry list (REQ-11, REQ-12). Rows come from the list projection, which has no password column (REQ-11.4,
 * REQ-12.2), and are ordered by the saved sort mode then filtered by the search text, in memory (ADR-17) and off
 * the main thread. Sorting runs only when the rows or the mode change; typing only filters the sorted list, so
 * results keep the chosen order (REQ-12.3). Any change to the tables emits again, so the list follows adds,
 * edits and deletes by itself (REQ-11.6).
 *
 * The search text lives here and nowhere else, so it goes with the vault branch on lock (REQ-12.6).
 */
class EntryListViewModel(
    rows: Flow<List<EntryRowProjection>>,
    sortMode: Flow<SortMode>,
    locale: () -> Locale = Locale::getDefault,
    compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    /** Text of the search field ("Cari judul, URL, atau username"). */
    val query = TextFieldState()

    val state: StateFlow<EntryListUiState> =
        combine(rows, sortMode) { projections, mode -> ListOrder.sort(projections, mode, locale()) }
            .combine(snapshotFlow { query.text.toString() }.distinctUntilChanged()) { sorted, text ->
                listState(sorted, ListOrder.filter(sorted, text), locale())
            }.flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Eagerly, EntryListUiState.Loading)

    override fun onCleared() {
        query.clearText()
    }
}

private fun listState(
    all: List<EntryRowProjection>,
    matches: List<EntryRowProjection>,
    locale: Locale,
): EntryListUiState =
    when {
        all.isEmpty() -> EntryListUiState.Empty
        matches.isEmpty() -> EntryListUiState.NoMatch
        else -> EntryListUiState.Content(matches.map { it.toListRow(locale) })
    }
