package io.github.andrealfabet.stored.ui.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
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

/** Dialogs of the form. */
enum class EditorDialog {
    /** "Buang perubahan?" (REQ-13.12). */
    DiscardChanges,

    /** "Hapus entri" confirmation. */
    ConfirmDelete,
}

/** How the form was left; the screen navigates away once this is set. */
sealed interface EditorExit {
    data object Closed : EditorExit

    /** The entry was soft-deleted; the list offers Urungkan for it (task 21.5). */
    data class Deleted(
        val entryId: String,
    ) : EditorExit
}

/**
 * Entry form (REQ-13). The fields live in [TextFieldState]s that the screen edits directly, so typed text never
 * passes through a `String` state of the ViewModel. "Simpan" copies the password into a `CharArray` for
 * [SaveEntryVersion] and wipes that copy afterwards.
 *
 * [entryId] is null for "Tambah entri". For "Edit entri" the current version is loaded when the form opens, its
 * password decrypted into the password field (REQ-13.2) and kept as a `CharArray` to tell whether anything
 * changed. [versions] is called on first use only; [delete] soft-deletes an entry.
 *
 * Every field and the kept password are cleared in [onCleared], which runs however the form goes away: save,
 * Kembali, delete, or a lock that drops the whole vault branch (REQ-13.13).
 */
class EntryEditorViewModel(
    private val entryId: String?,
    private val versions: () -> EntryVersions,
    private val clipboard: SecretClipboard,
    private val delete: suspend (entryId: String) -> Unit = {},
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

    var deleteFailed by mutableStateOf(false)
        private set

    var dialog by mutableStateOf<EditorDialog?>(null)
        private set

    var exit by mutableStateOf<EditorExit?>(null)
        private set

    /** The loaded password, kept to compare with the field; wiped in [onCleared]. */
    private var original: CharArray? = null

    /** REQ-13.3: a title that is not only spaces and a non-empty password. */
    val canSave: Boolean
        get() = idle && !loadFailed && title.text.isNotBlank() && password.text.isNotEmpty()

    private val idle: Boolean get() = !loading && !saving && exit == null

    /** True when any field differs from what the form opened with (empty for a new entry). */
    val hasChanges: Boolean
        get() {
            val info = current
            return if (info == null) {
                listOf(title, url, username, password).any { it.text.isNotEmpty() }
            } else {
                title.text.toString() != info.fields.title ||
                    url.text.toString() != info.fields.url.orEmpty() ||
                    username.text.toString() != info.fields.username.orEmpty() ||
                    !password.text.sameAs(original)
            }
        }

    init {
        if (entryId != null) viewModelScope.launch { load(entryId) }
    }

    private suspend fun load(id: String) {
        try {
            val store = versions()
            val info = checkNotNull(store.currentInfo(id)) { "No such entry" }
            val secret = checkNotNull(store.decryptCurrent(id)) { "No such entry" }
            original = secret
            title.setTextAndPlaceCursorAtEnd(info.fields.title)
            url.setTextAndPlaceCursorAtEnd(info.fields.url.orEmpty())
            username.setTextAndPlaceCursorAtEnd(info.fields.username.orEmpty())
            // Appending a CharBuffer copies the characters into the field without making a String.
            password.edit { append(CharBuffer.wrap(secret)) }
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
            val ok = attempt { SaveEntryVersion(versions())(entryId, draft) }
            typed.fill('\u0000')
            saving = false
            if (ok) exit = EditorExit.Closed else failed = true
        }
    }

    /** Kembali, from the top bar or the system: asks first when something changed (REQ-13.12). */
    fun onBack() {
        if (exit != null || saving) return
        if (hasChanges) dialog = EditorDialog.DiscardChanges else exit = EditorExit.Closed
    }

    fun onDiscardConfirm() {
        dialog = null
        exit = EditorExit.Closed
    }

    fun onDeleteClick() {
        if (entryId != null && idle) dialog = EditorDialog.ConfirmDelete
    }

    fun onDeleteConfirm() {
        val id = entryId ?: return
        dialog = null
        saving = true
        deleteFailed = false
        viewModelScope.launch {
            val ok = attempt { delete(id) }
            saving = false
            if (ok) exit = EditorExit.Deleted(id) else deleteFailed = true
        }
    }

    fun onDialogDismiss() {
        dialog = null
    }

    /**
     * "Salin username" / "Salin URL" (REQ-13.6) for [field], one of this form's fields: through the same clipboard
     * path as passwords (REQ-19).
     */
    fun onCopy(field: TextFieldState) {
        val chars = field.text.trim().toCharArray()
        if (chars.isEmpty()) return
        try {
            clipboard.copySecret(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    override fun onCleared() {
        listOf(title, url, username, password).forEach { it.clearText() }
        original?.fill('\u0000')
        original = null
    }
}

/** Runs [block]; any failure but cancellation returns false and leaves the form as it was. */
private suspend fun attempt(block: suspend () -> Unit): Boolean =
    try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
    ) {
        false
    }

private fun CharSequence.toCharArray(): CharArray = CharArray(length) { this[it] }

/** Compares in place, without copying the field's text into another array. */
private fun CharSequence.sameAs(chars: CharArray?): Boolean {
    val other = chars ?: CharArray(0)
    if (length != other.size) return false
    var diff = 0
    for (i in indices) diff = diff or (this[i].code xor other[i].code)
    return diff == 0
}
