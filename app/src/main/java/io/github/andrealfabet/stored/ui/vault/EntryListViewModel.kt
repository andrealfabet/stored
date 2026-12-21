package io.github.andrealfabet.stored.ui.vault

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
}

/**
 * The entry list (REQ-11). Rows come from the list projection, which has no password column (REQ-11.4), and are
 * ordered in memory by the saved sort mode (ADR-17) off the main thread. Any change to the tables emits again,
 * so the list follows adds, edits and deletes by itself (REQ-11.6).
 */
class EntryListViewModel(
    rows: Flow<List<EntryRowProjection>>,
    sortMode: Flow<SortMode>,
    locale: () -> Locale = Locale::getDefault,
    compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    val state: StateFlow<EntryListUiState> =
        combine(rows, sortMode) { projections, mode ->
            if (projections.isEmpty()) {
                EntryListUiState.Empty
            } else {
                val l = locale()
                EntryListUiState.Content(ListOrder.sort(projections, mode, l).map { it.toListRow(l) })
            }
        }.flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Eagerly, EntryListUiState.Loading)
}
