package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.data.ListPrefs
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What "Urungkan" after "Urutan diubah ke Manual" puts back: the `sort_index` of every entry and the old mode. */
class OrderUndo(
    val sortIndexes: Map<String, Long>,
    val mode: SortMode,
)

/**
 * The list order (REQ-18). [mode] is the saved one; [choose] saves a new one in [ListPrefs], a non-secret app
 * preference that outlives locks (REQ-18.1 to REQ-18.4).
 *
 * [dropped] stores a dragged order in one transaction, with no new version (REQ-18.6, REQ-18.10). When the mode
 * was not Manual, it first keeps a snapshot of `sort_index` and the mode, switches to Manual from the order on
 * screen, and offers "Urungkan" for 5 seconds ([undo]), which puts both back (REQ-18.7).
 */
class SortChoice(
    private val scope: CoroutineScope,
    private val prefs: ListPrefs,
    private val manual: ManualOrderAccess = ManualOrderAccess(),
) {
    val mode: StateFlow<SortMode> = prefs.sortMode.stateIn(scope, SharingStarted.Eagerly, SortMode.DEFAULT)

    private val undoFlow = MutableStateFlow<OrderUndo?>(null)

    /** "Urutan diubah ke Manual" on screen, if any. */
    val undo: StateFlow<OrderUndo?> = undoFlow

    private val steps = Mutex()
    private var timer: Job? = null

    fun choose(mode: SortMode) {
        scope.launch { prefs.setSortMode(mode) }
    }

    /** A drag, or a TalkBack move, ended with the rows in [ids]. */
    fun dropped(ids: List<String>) {
        scope.launch {
            steps.withLock {
                val before = prefs.currentSortMode()
                if (before == SortMode.MANUAL) {
                    manual.apply(ids)
                } else {
                    val snapshot = manual.snapshot()
                    manual.apply(ids)
                    prefs.setSortMode(SortMode.MANUAL)
                    offerUndo(OrderUndo(snapshot, before))
                }
            }
        }
    }

    /** "Urungkan": the old `sort_index` values and the old mode come back. */
    fun undo() {
        scope.launch {
            steps.withLock {
                val pending = undoFlow.value ?: return@withLock
                timer?.cancel()
                undoFlow.value = null
                manual.restore(pending.sortIndexes)
                prefs.setSortMode(pending.mode)
            }
        }
    }

    /** Another snackbar took the place (a delete): the change stays. */
    fun dismissUndo() {
        timer?.cancel()
        undoFlow.value = null
    }

    private fun offerUndo(undo: OrderUndo) {
        timer?.cancel()
        undoFlow.value = undo
        timer =
            scope.launch {
                delay(UNDO_MILLIS)
                undoFlow.value = null
            }
    }
}
