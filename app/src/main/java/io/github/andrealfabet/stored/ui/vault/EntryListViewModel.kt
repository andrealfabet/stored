package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.data.ListPrefs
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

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

/** Result of decrypting a password for the popup. */
sealed interface PasswordRead {
    /** The caller owns [chars] and zero-fills them. */
    class Ok(
        val chars: CharArray,
    ) : PasswordRead

    data object Failed : PasswordRead
}

/**
 * What the list may do to entries. [copy] hands a password to the clipboard (CopyPassword) and [read] decrypts
 * one for the popup; neither leaves plaintext in the ViewModel. [softDelete], [restore] and [purge] are the
 * repository's delete steps (ADR-15); [order] is the manual order (REQ-18).
 */
class EntryAccess(
    val copy: suspend (String) -> CopyResult = { CopyResult.NotCopied },
    val read: suspend (String) -> PasswordRead? = { null },
    val softDelete: suspend (List<String>) -> Unit = {},
    val restore: suspend (List<String>) -> Unit = {},
    val purge: suspend (List<String>) -> Unit = {},
    val order: ManualOrderAccess = ManualOrderAccess(),
)

/**
 * The manual order in the database: [apply] writes a dragged order in one transaction (ADR-13); [snapshot] and
 * [restore] keep and put back every `sort_index` for "Urungkan" (REQ-18.7).
 */
class ManualOrderAccess(
    val apply: suspend (List<String>) -> Unit = {},
    val snapshot: suspend () -> Map<String, Long> = { emptyMap() },
    val restore: suspend (Map<String, Long>) -> Unit = {},
)

/** One-off message over the list. */
enum class ListNotice {
    /** "Password tidak bisa dibaca" (REQ-14.4). */
    ReadFailed,

    /** "Vault dipulihkan dari backup" (REQ-29.6). */
    VaultRestored,

    /** "Import dibatalkan" (REQ-30.3). */
    ImportUndone,
}

/**
 * When a tap on a row went down and up, and the system's double-tap window (`ViewConfiguration`) at that
 * time. TalkBack's click action has none: it always copies.
 */
data class TapTiming(
    val downMillis: Long,
    val upMillis: Long,
    val doubleTapTimeoutMillis: Long,
)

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
    prefs: ListPrefs,
    private val entries: EntryAccess = EntryAccess(),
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

    /** Last known title of every entry shown, for "<judul> dihapus" after the row is gone. */
    private val titles = ConcurrentHashMap<String, String>()

    /** Delete with "Urungkan" (REQ-16.2 to REQ-16.6). */
    val deletes = UndoDeletes(viewModelScope, entries, titles::get)

    /** Select mode (REQ-17). */
    val selection = Selection()

    /** "Urutan: <mode>" and its sheet (REQ-18.1 to REQ-18.4). */
    val order = SortChoice(viewModelScope, prefs, entries.order)

    private val revealIdFlow = MutableStateFlow<String?>(null)

    /** Entry whose "Lihat password" popup is open, if any (REQ-15.1). The password itself is not kept here. */
    val revealId: StateFlow<String?> = revealIdFlow

    /** Row and time of the last tap that copied, to tell a second tap within the double-tap window. */
    private var lastCopyTap: Pair<String, Long>? = null

    /** Taps copy one at a time, so the clipboard ends with the last row tapped. */
    private val copies = Mutex()
    private var copiedTimer: Job? = null
    private var noticeTimer: Job? = null

    val state: StateFlow<EntryListUiState> =
        combine(
            combine(rows, prefs.sortMode) { projections, mode ->
                projections.forEach { titles[it.id] = it.title }
                ListOrder.sort(projections, mode, locale())
            }.flowOn(compute),
            // The search text is snapshot state: read it on the main thread only, where the field writes it.
            snapshotFlow { query.text.toString() }.distinctUntilChanged(),
        ) { sorted, text -> sorted to text }
            .map { (sorted, text) ->
                withContext(compute) { listState(sorted, ListOrder.filter(sorted, text), locale()) }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, EntryListUiState.Loading)

    /**
     * A tap on row [id] (REQ-14.1): the row calls this on the finger's up, without waiting to see whether a
     * second tap follows (ADR-12), so the first tap copies at once. A second tap on the same row that goes down
     * within the double-tap window opens "Lihat password" instead and copies nothing more (REQ-15.1).
     */
    fun onTap(
        id: String,
        timing: TapTiming? = null,
    ) {
        // In select mode a tap selects, it never copies (REQ-14.5).
        if (selection.active) {
            selection.toggle(id)
            return
        }
        if (isSecondTap(id, timing)) {
            lastCopyTap = null
            revealIdFlow.value = id
            return
        }
        lastCopyTap = timing?.let { id to it.upMillis }
        copyNow(id)
    }

    private fun isSecondTap(
        id: String,
        timing: TapTiming?,
    ): Boolean {
        val last = lastCopyTap ?: return false
        return timing != null && last.first == id && timing.downMillis - last.second <= timing.doubleTapTimeoutMillis
    }

    /** TalkBack action "Lihat password", and anything else that opens the popup directly. */
    fun onReveal(id: String) {
        revealIdFlow.value = id
    }

    /** The popup closed, for whatever reason. */
    fun onRevealClosed() {
        revealIdFlow.value = null
    }

    /**
     * Decrypts the current password of [id] for the popup, off the main thread. The caller owns the result and must
     * zero-fill it (REQ-15.8). Null when it cannot be read; a failed GCM check also shows "Password tidak bisa
     * dibaca" (REQ-14.4) and closes the popup.
     */
    suspend fun readPassword(id: String): CharArray? {
        val result = withContext(compute) { entries.read(id) }
        if (result is PasswordRead.Ok) return result.chars
        onRevealClosed()
        if (result == PasswordRead.Failed) show(ListNotice.ReadFailed)
        return null
    }

    /** "Salin" in the popup and the row tap share one path. */
    fun copyNow(id: String) {
        viewModelScope.launch {
            val result =
                copies.withLock {
                    trace.section(COPY_TRACE) { withContext(compute) { entries.copy(id) } }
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

    /**
     * The whole vault was replaced by an import (REQ-29.6, REQ-29.8, ADR-31). The rows of every Urungkan offer and of
     * select mode are gone, so those are dropped without touching the database, and the list says [notice].
     */
    fun vaultReplaced(notice: ListNotice) {
        deletes.drop()
        order.dismissUndo()
        selection.clear()
        revealIdFlow.value = null
        show(notice)
    }

    override fun onCleared() {
        query.clearText()
        titles.clear()
    }
}

/** Confirmed "Hapus N entri": one soft delete for all, then Urungkan for all of them (REQ-17.5). */
fun EntryListViewModel.deleteSelected() {
    val ids = selection.state.value ?: return
    selection.clear()
    deletes.delete(ids.toList())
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
