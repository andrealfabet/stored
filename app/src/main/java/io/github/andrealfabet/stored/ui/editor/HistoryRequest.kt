package io.github.andrealfabet.stored.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A pending "open the history of this entry" for the screen to act on once (REQ-22.1). */
class HistoryRequest {
    var entryId by mutableStateOf<String?>(null)
        private set

    fun open(entryId: String) {
        this.entryId = entryId
    }

    /** The screen navigated; coming back must not open it again. */
    fun opened() {
        entryId = null
    }
}
