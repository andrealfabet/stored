package io.github.andrealfabet.stored.data

import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** [ListPrefs] in memory, for tests. */
class InMemoryListPrefs(
    initial: SortMode = SortMode.DEFAULT,
) : ListPrefs {
    private val state = MutableStateFlow(initial)

    override val sortMode: StateFlow<SortMode> = state

    override suspend fun setSortMode(mode: SortMode) {
        state.value = mode
    }

    override suspend fun clear() {
        state.value = SortMode.DEFAULT
    }
}
