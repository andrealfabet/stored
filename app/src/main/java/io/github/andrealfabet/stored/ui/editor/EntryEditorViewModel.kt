package io.github.andrealfabet.stored.ui.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.domain.EntryDraft
import io.github.andrealfabet.stored.domain.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Entry form (REQ-13). The fields live in [TextFieldState]s that the screen edits directly, so typed text never
 * passes through a `String` state of the ViewModel. "Simpan" copies the password into a `CharArray` for
 * [save] and wipes that copy afterwards.
 *
 * [entryId] is null for "Tambah entri".
 */
class EntryEditorViewModel(
    private val entryId: String?,
    private val save: suspend (entryId: String?, draft: EntryDraft) -> SaveResult,
) : ViewModel() {
    val title = TextFieldState()
    val url = TextFieldState()
    val username = TextFieldState()
    val password = TextFieldState()

    val isNew: Boolean get() = entryId == null

    var saving by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    /** True once the entry is saved; the screen then leaves the form (REQ-13.7). */
    var closed by mutableStateOf(false)
        private set

    /** REQ-13.3: a title that is not only spaces and a non-empty password. */
    val canSave: Boolean
        get() = !saving && !closed && title.text.isNotBlank() && password.text.isNotEmpty()

    fun onSave() {
        if (!canSave) return
        saving = true
        failed = false
        val typed = password.text.let { text -> CharArray(text.length) { text[it] } }
        val draft = EntryDraft(title.text.toString(), url.text.toString(), username.text.toString(), typed)
        viewModelScope.launch {
            try {
                save(entryId, draft)
                closed = true
            } catch (e: CancellationException) {
                throw e
            } catch (
                // Any failure leaves the form open with its text, so nothing typed is lost.
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
            ) {
                failed = true
            } finally {
                typed.fill('\u0000')
                saving = false
            }
        }
    }
}
