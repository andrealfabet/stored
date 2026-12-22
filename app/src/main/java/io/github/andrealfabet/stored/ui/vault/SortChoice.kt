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
) {
    val mode: StateFlow<SortMode> = prefs.sortMode.stateIn(scope, SharingStarted.Eagerly, SortMode.DEFAULT)

    fun choose(mode: SortMode) {
        scope.launch { prefs.setSortMode(mode) }
    }
}
