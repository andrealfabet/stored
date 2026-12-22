package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.data.ListPrefs
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The list order chosen in "Urutkan daftar" (ui-17, REQ-18.1 to REQ-18.4). [mode] is the saved one; [choose]
 * saves a new one in [ListPrefs], a non-secret app preference, and the list re-sorts as soon as it is stored.
 * It outlives locks, so the next unlock uses it again.
 */
class SortChoice(
    private val scope: CoroutineScope,
    private val prefs: ListPrefs,
    private val applyManualOrder: suspend (List<String>) -> Unit = {},
) {
    val mode: StateFlow<SortMode> = prefs.sortMode.stateIn(scope, SharingStarted.Eagerly, SortMode.DEFAULT)

    fun choose(mode: SortMode) {
        scope.launch { prefs.setSortMode(mode) }
    }

    /**
     * A drag ended with the rows in [ids] (REQ-18.6): one transaction renumbers `sort_index`, with no new
     * version (REQ-18.10); then the list shows the Manual order.
     */
    fun dropped(ids: List<String>) {
        scope.launch {
            applyManualOrder(ids)
            if (mode.value != SortMode.MANUAL) prefs.setSortMode(SortMode.MANUAL)
        }
    }
}
