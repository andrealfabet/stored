package io.github.andrealfabet.stored.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet

/** [SecurityPrefs] in memory, for tests. */
class InMemorySecurityPrefs(
    initial: SecuritySettings = SecuritySettings(),
) : SecurityPrefs {
    private val state = MutableStateFlow(initial)

    override val settings: StateFlow<SecuritySettings> = state

    override suspend fun update(transform: (SecuritySettings) -> SecuritySettings) = state.updateAndGet(transform)

    override suspend fun clear() {
        state.value = SecuritySettings()
    }
}
