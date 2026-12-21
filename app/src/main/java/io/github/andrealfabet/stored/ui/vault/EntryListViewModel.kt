package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.CopyResult
import io.github.andrealfabet.stored.domain.ListOrder
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.PerfTrace
import io.github.andrealfabet.stored.security.section
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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

/** One-off message over the list. */
enum class ListNotice {
    /** "Password tidak bisa dibaca" (REQ-14.4). */
    ReadFailed,
}

/** How long the "Disalin" mark stays on a row (REQ-14.2). */
const val COPIED_MARK_MILLIS = 1_500L

/** How long a message without action stays up. */
const val NOTICE_MILLIS = 4_000L

/** Trace section of a tap to copy, from the tap to the clip being set (REQ-NF.7). */
const val COPY_TRACE = "stored.copy"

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
    private val copy: suspend (String) -> CopyResult = { CopyResult.NotCopied },
    private val trace: PerfTrace = PerfTrace.None,
    private val locale: () -> Locale = Locale::getDefault,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    /** Text of the search field ("Cari judul, URL, atau username"). */
    val query = TextFieldState()

    private val copiedIdFlow = MutableStateFlow<String?>(null)

    /** Row showing "Disalin" right now, if any (REQ-14.2). */
    val copiedId: StateFlow<String?> = copiedIdFlow

    private val noticeFlow = MutableStateFlow<ListNotice?>(null)

    /** Message shown over the list, if any. */
    val notice: StateFlow<ListNotice?> = noticeFlow

    /** Taps copy one at a time, so the clipboard ends with the last row tapped. */
    private val copies = Mutex()
    private var copiedTimer: Job? = null
    private var noticeTimer: Job? = null

    val state: StateFlow<EntryListUiState> =
        combine(rows, sortMode) { projections, mode -> ListOrder.sort(projections, mode, locale()) }
            .combine(snapshotFlow { query.text.toString() }.distinctUntilChanged()) { sorted, text ->
                listState(sorted, ListOrder.filter(sorted, text), locale())
            }.flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Eagerly, EntryListUiState.Loading)

    /**
     * A tap on row [id] (REQ-14.1): the row calls this on the finger's up, without waiting to see whether a
     * second tap follows (ADR-12). Decrypts and copies off the main thread; the plaintext never reaches this class.
     */
    fun onTap(id: String) {
        viewModelScope.launch {
            val result =
                copies.withLock {
                    trace.section(COPY_TRACE) { withContext(compute) { copy(id) } }
                }
            when (result) {
                CopyResult.Copied -> markCopied(id)

                CopyResult.ReadFailed -> show(ListNotice.ReadFailed)

                // Deleted or locked meanwhile: the list is about to change, nothing to say.
                CopyResult.NotCopied -> Unit
            }
        }
    }

    private fun markCopied(id: String) {
        copiedTimer?.cancel()
        copiedIdFlow.value = id
        copiedTimer =
            viewModelScope.launch {
                delay(COPIED_MARK_MILLIS)
                copiedIdFlow.value = null
            }
    }

    private fun show(notice: ListNotice) {
        noticeTimer?.cancel()
        noticeFlow.value = notice
        noticeTimer =
            viewModelScope.launch {
                delay(NOTICE_MILLIS)
                noticeFlow.value = null
            }
    }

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
