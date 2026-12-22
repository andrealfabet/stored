package io.github.andrealfabet.stored.ui.vault

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Select mode of the list (ui-08, REQ-17). [state] is null outside the mode, else the selected entry ids. The
 * mode ends by itself when nothing is left selected (REQ-17.3).
 */
class Selection {
    private val ids = MutableStateFlow<Set<String>?>(null)

    val state: StateFlow<Set<String>?> = ids

    val active: Boolean get() = ids.value != null

    /** Long press on a row (REQ-17.1); in the mode already, it adds the row. */
    fun start(id: String) {
        ids.value = ids.value.orEmpty() + id
    }

    /** A tap in select mode (REQ-14.5). */
    fun toggle(id: String) {
        val now = ids.value ?: return
        ids.value = (if (id in now) now - id else now + id).ifEmpty { null }
    }

    /** "Pilih semua": the rows on screen, so only the search results while searching (REQ-17.6). */
    fun selectAll(visible: List<String>) {
        if (active && visible.isNotEmpty()) ids.value = visible.toSet()
    }

    /** "Batal pilih", Kembali, or after a delete (REQ-17.3, REQ-17.5). */
    fun clear() {
        ids.value = null
    }
}
