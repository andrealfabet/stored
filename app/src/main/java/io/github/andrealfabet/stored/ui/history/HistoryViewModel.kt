package io.github.andrealfabet.stored.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.domain.EntryHistory
import io.github.andrealfabet.stored.domain.HistoryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the "Riwayat versi" screen shows (spec 3 design.md section 6). Holds no password (REQ-23.5). */
sealed interface HistoryUiState {
    /** Top bar only, while the first history is read (REQ-22.5). */
    data object Loading : HistoryUiState

    data class Content(
        val entryTitle: String,
        val items: List<HistoryItem>,
    ) : HistoryUiState

    /** The entry no longer exists; the screen goes back to the list (REQ-22.5). */
    data object Gone : HistoryUiState
}

/**
 * State of the history screen of one entry. [history] is [io.github.andrealfabet.stored.domain.ReadHistory] for
 * that entry: it recomputes off the main thread on every write, so a version written elsewhere shows up here.
 * A read that fails (the vault locked meanwhile) keeps the last state; the lock drops this screen anyway.
 */
class HistoryViewModel(
    history: Flow<EntryHistory?>,
) : ViewModel() {
    val state: StateFlow<HistoryUiState> =
        history
            .map { it?.let { h -> HistoryUiState.Content(h.title, h.items) } ?: HistoryUiState.Gone }
            .catch { }
            .stateIn(viewModelScope, SharingStarted.Eagerly, HistoryUiState.Loading)
}
