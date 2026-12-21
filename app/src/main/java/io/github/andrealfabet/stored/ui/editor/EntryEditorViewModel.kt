package io.github.andrealfabet.stored.ui.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.data.CurrentVersionInfo
import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.domain.EntryDraft
import io.github.andrealfabet.stored.domain.SaveEntryVersion
import io.github.andrealfabet.stored.domain.SecretClipboard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.nio.CharBuffer

/**
 * Entry form (REQ-13). The fields live in [TextFieldState]s that the screen edits directly, so typed text never
 * passes through a `String` state of the ViewModel. "Simpan" copies the password into a `CharArray` for
 * [SaveEntryVersion] and wipes that copy afterwards.
 *
 * [entryId] is null for "Tambah entri". For "Edit entri" the current version is loaded when the form opens, its
 * password decrypted straight into the password field (REQ-13.2). [versions] is called on first use only.
 */
class EntryEditorViewModel(
    private val entryId: String?,
    private val versions: () -> EntryVersions,
    private val clipboard: SecretClipboard,
) : ViewModel() {
    val title = TextFieldState()
    val url = TextFieldState()
    val username = TextFieldState()
    val password = TextFieldState()

    val isNew: Boolean get() = entryId == null

    var loading by mutableStateOf(entryId != null)
        private set

    /** The current version could not be read (missing, or its password failed to decrypt). */
    var loadFailed by mutableStateOf(false)
        private set

    /** Version number and time shown in the edit form (REQ-13.11); null for a new entry. */
    var current by mutableStateOf<CurrentVersionInfo?>(null)
        private set

    var saving by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    /** True once the entry is saved; the screen then leaves the form (REQ-13.7, REQ-13.9). */
    var closed by mutableStateOf(false)
        private set

    /** REQ-13.3: a title that is not only spaces and a non-empty password. */
    val canSave: Boolean
        get() =
            !loading && !loadFailed && !saving && !closed && title.text.isNotBlank() && password.text.isNotEmpty()

    init {
        if (entryId != null) viewModelScope.launch { load(entryId) }
    }

    private suspend fun load(id: String) {
        try {
            val store = versions()
            val info = checkNotNull(store.currentInfo(id)) { "No such entry" }
            val secret = checkNotNull(store.decryptCurrent(id)) { "No such entry" }
            try {
                title.setTextAndPlaceCursorAtEnd(info.fields.title)
                url.setTextAndPlaceCursorAtEnd(info.fields.url.orEmpty())
                username.setTextAndPlaceCursorAtEnd(info.fields.username.orEmpty())
                // Appending a CharBuffer copies the characters into the field without making a String.
                password.edit { append(CharBuffer.wrap(secret)) }
            } finally {
                secret.fill('\u0000')
            }
            current = info
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            loadFailed = true
        } finally {
            loading = false
        }
    }

    fun onSave() {
        if (!canSave) return
        saving = true
        failed = false
        val typed = password.text.toCharArray()
        val draft = EntryDraft(title.text.toString(), url.text.toString(), username.text.toString(), typed)
        viewModelScope.launch {
            try {
                SaveEntryVersion(versions())(entryId, draft)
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

    /** "Salin username" (REQ-13.6): through the same clipboard path as passwords (REQ-19). */
    fun onCopyUsername() = copy(username)

    /** "Salin URL" (REQ-13.6). */
    fun onCopyUrl() = copy(url)

    private fun copy(field: TextFieldState) {
        val chars = field.text.trim().toCharArray()
        if (chars.isEmpty()) return
        try {
            clipboard.copySecret(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun CharSequence.toCharArray(): CharArray = CharArray(length) { this[it] }
}
