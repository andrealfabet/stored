package io.github.andrealfabet.stored.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.domain.EntryHistory
import io.github.andrealfabet.stored.domain.HistoryItem
import io.github.andrealfabet.stored.domain.RestoreResult
import io.github.andrealfabet.stored.security.PerfTrace
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the "Riwayat versi" screen shows (spec 3 design.md section 6). Holds no password (REQ-23.5). */
sealed interface HistoryUiState {
    /** Top bar only, while the first history is read (REQ-22.5). */
    data object Loading : HistoryUiState

    /** [restoring] turns every "Pulihkan" off until the running one ends (ADR-23). */
    data class Content(
        val entryTitle: String,
        val items: List<HistoryItem>,
        val restoring: Boolean = false,
    ) : HistoryUiState

    /** The entry no longer exists; the screen goes back to the list (REQ-22.5). */
    data object Gone : HistoryUiState
}

/** Snackbar after "Pulihkan" (ADR-23); [Failed] says nothing about why (REQ-24.6). */
sealed interface HistoryMessage {
    data class Restored(
        val versionNo: Int,
    ) : HistoryMessage

    data class Same(
        val versionNo: Int,
    ) : HistoryMessage

    data object Failed : HistoryMessage
}

/** Async trace section from opening the screen to its first history (REQ-NF.10), seen in Perfetto. */
const val HISTORY_TRACE = "stored.history"

/** How long a message stays, as the list's notices (ADR-23). */
const val HISTORY_MESSAGE_MILLIS = 4_000L

/**
 * State of the history screen of one entry. [history] is [io.github.andrealfabet.stored.domain.ReadHistory] for
 * that entry: it recomputes off the main thread on every write, so a restored version shows up at the top by itself
 * (REQ-24.5). [restore] is [io.github.andrealfabet.stored.domain.RestoreVersion] for that entry, run on [compute]
 * (REQ-25.2). A read that fails (the vault locked meanwhile) keeps the last state; the lock drops this screen anyway.
 * [trace] times the first read as [HISTORY_TRACE], from creation (the screen opens) to the first history.
 */
class HistoryViewModel(
    history: Flow<EntryHistory?>,
    private val restore: suspend (versionNo: Int) -> RestoreResult = { RestoreResult.Failed },
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    trace: PerfTrace = PerfTrace.None,
) : ViewModel() {
    private val openCookie = trace.begin(HISTORY_TRACE)
    private var opened = false

    private val restoring = MutableStateFlow(false)
    private val messageFlow = MutableStateFlow<HistoryMessage?>(null)
    private var messageTimer: Job? = null

    val message: StateFlow<HistoryMessage?> = messageFlow.asStateFlow()

    /** True once a version was restored here; the edit form then loads the current version again (ADR-22). */
    var restoredAny = false
        private set

    val state: StateFlow<HistoryUiState> =
        history
            .map { it?.let { h -> HistoryUiState.Content(h.title, h.items) } ?: HistoryUiState.Gone }
            .onEach {
                if (!opened) {
                    opened = true
                    trace.end(HISTORY_TRACE, openCookie)
                }
            }.catch { }
            .combine(restoring) { state, busy ->
                if (state is HistoryUiState.Content) state.copy(restoring = busy) else state
            }.stateIn(viewModelScope, SharingStarted.Eagerly, HistoryUiState.Loading)

    /** "Pulihkan" on version [versionNo]. Ignored while another restore runs, so two quick taps write once. */
    fun onRestore(versionNo: Int) {
        if (restoring.value) return
        restoring.value = true
        viewModelScope.launch {
            try {
                val result = withContext(compute) { restore(versionNo) }
                show(
                    when (result) {
                        is RestoreResult.Restored -> {
                            restoredAny = true
                            HistoryMessage.Restored(result.from)
                        }

                        is RestoreResult.Unchanged -> {
                            HistoryMessage.Same(result.versionNo)
                        }

                        RestoreResult.Failed -> {
                            HistoryMessage.Failed
                        }
                    },
                )
            } finally {
                restoring.value = false
            }
        }
    }

    private fun show(message: HistoryMessage) {
        messageTimer?.cancel()
        messageFlow.value = message
        messageTimer =
            viewModelScope.launch {
                delay(HISTORY_MESSAGE_MILLIS)
                messageFlow.value = null
            }
    }
}
